package com.example.demo.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.demo.MainActivity
import com.example.demo.R
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaStore
import com.example.demo.data.AgendaTime
import com.example.demo.data.ScheduleStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 日程闹钟：
 * - 每条日程只排「下一次」闹钟，触发后自动续排下一次；
 * - 每天 00:05 由 [ReminderScheduler] 再兜底刷新一次；
 * - 到点后发高优先级通知，并用用户选择的铃声播放 30 秒。
 */
object AgendaScheduler {

    private const val TAG = "AgendaDebug"
    const val CHANNEL_ID = "agenda_reminder"

    const val ACTION_FIRE = "com.example.demo.action.AGENDA_FIRE"
    const val ACTION_STOP = "com.example.demo.action.AGENDA_STOP"

    private const val NOTIFICATION_BASE = 7100
    private const val MAX_RING_MS = 30_000L

    private val handler = Handler(Looper.getMainLooper())
    private var currentRingtone: Ringtone? = null
    private val stopRunnable = Runnable { stopRingtone("timeout") }

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "日程提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "自定义日程到点提醒，使用你选择的铃声"
            // 通知本身静音，铃声由 AgendaScheduler 精确控制（可选自定义铃声）
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun canScheduleExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    /** 跳系统「闹钟和提醒」授权页；返回后界面会通过 onResume 重新检查 */
    fun requestExactAlarmPermission(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${ctx.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Log.w(TAG, "open exact alarm settings failed", it) }
    }

    fun notificationId(id: Long): Int =
        NOTIFICATION_BASE + (id % 100_000L).toInt()

    /** 重新排全部日程：启用且还有下次 -> 排闹钟；其余取消 */
    fun reschedule(ctx: Context) {
        ensureChannel(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val termStart = runCatching {
            ScheduleStore(ctx).load()?.meta?.termStartEpochDay
        }.getOrNull()
        val now = System.currentTimeMillis()

        runCatching { AgendaStore(ctx).load() }.getOrDefault(emptyList()).forEach { item ->
            val pi = firePendingIntent(ctx, item.id)
            runCatching { am.cancel(pi) }

            if (!item.enabled) {
                Log.d(TAG, "reschedule cancel id=${item.id} (disabled)")
                return@forEach
            }
            val next = AgendaTime.nextOccurrenceMillis(item, termStart, now)
            if (next == null) {
                Log.d(TAG, "reschedule id=${item.id} no future occurrence")
                return@forEach
            }
            scheduleAlarm(am, next, pi)
            Log.d(
                TAG,
                "reschedule id=${item.id} title=${item.title} at=${formatMillis(next)}",
            )
        }
    }

    /** 取消某条日程的闹钟（删除时用；reschedule 看不到已删记录） */
    fun cancel(ctx: Context, id: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(firePendingIntent(ctx, id)) }
        Log.d(TAG, "cancel id=$id")
    }

    /** 闹钟到点：通知 + 铃声 + 续排 */
    fun fire(ctx: Context, item: AgendaItem) {
        if (!item.enabled) {
            Log.d(TAG, "fire skipped disabled id=${item.id}")
            return
        }
        ensureChannel(ctx)
        val title = item.title.ifBlank { "日程提醒" }
        val time = item.timeLabel
        val body = buildString {
            append(time)
            append(" · ")
            append(AgendaTime.durationLabel(item.durationMinutes))
            if (item.note.isNotBlank()) {
                append("\n")
                append(item.note)
            }
        }

        val stopPi = stopPendingIntent(ctx, item.id)
        val openApp = PendingIntent.getActivity(
            ctx,
            0,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_calendar)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull() ?: time)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .setDeleteIntent(stopPi)
            .addAction(android.R.drawable.ic_media_pause, "停止铃声", stopPi)
            .build()

        try {
            ctx.getSystemService(NotificationManager::class.java)
                ?.notify(notificationId(item.id), notification)
            Log.d(TAG, "fire notify id=${item.id} title=$title time=$time")
        } catch (e: Exception) {
            Log.e(TAG, "fire notify failed id=${item.id}", e)
        }

        playRingtone(ctx, item.ringtone, MAX_RING_MS)

        // 不在这里改 agenda.json：界面持有自己的 StateFlow，
        // 后台直接改文件会造成「列表开关」与持久化数据不一致。
        // 仅一次日程响过后没有下一次，scheduleNext 会自动取消闹钟。
        scheduleNext(ctx, item.id)
    }

    /** 触发后为单条日程续排 */
    private fun scheduleNext(ctx: Context, id: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val item = runCatching { AgendaStore(ctx).load().firstOrNull { it.id == id } }
            .getOrNull() ?: return
        val pi = firePendingIntent(ctx, id)
        runCatching { am.cancel(pi) }
        if (!item.enabled) return

        val termStart = runCatching {
            ScheduleStore(ctx).load()?.meta?.termStartEpochDay
        }.getOrNull()
        // +2 秒缓冲：避免闹钟在 16:05:00 前几毫秒送达时，又把同一场重排一次
        val next = AgendaTime.nextOccurrenceMillis(
            item,
            termStart,
            System.currentTimeMillis() + 2_000L,
        ) ?: return
        scheduleAlarm(am, next, pi)
        Log.d(TAG, "reschedule next id=$id at=${formatMillis(next)}")
    }

    private fun scheduleAlarm(am: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure { Log.e(TAG, "schedule alarm failed", it) }
        Log.d(TAG, "alarm set exact=$exact at=${formatMillis(triggerAt)}")
    }

    private fun firePendingIntent(ctx: Context, id: Long): PendingIntent {
        val intent = Intent(ctx, AgendaReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra("id", id)
        }
        return PendingIntent.getBroadcast(
            ctx,
            (id and 0x7FFFFFFFL).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun stopPendingIntent(ctx: Context, id: Long): PendingIntent {
        val intent = Intent(ctx, AgendaReceiver::class.java).apply {
            action = ACTION_STOP
            putExtra("id", id)
        }
        return PendingIntent.getBroadcast(
            ctx,
            notificationId(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 编辑页「试听」：只响 5 秒 */
    fun playPreview(ctx: Context, ringtoneUri: String) {
        playRingtone(ctx, ringtoneUri, 5_000L)
    }

    private fun playRingtone(ctx: Context, ringtoneUri: String, maxMs: Long) {
        stopRingtone("replace")
        val candidates = buildList {
            if (ringtoneUri.isNotBlank()) {
                runCatching { Uri.parse(ringtoneUri) }.getOrNull()?.let(::add)
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let(::add)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let(::add)
        }.distinct()

        for (uri in candidates) {
            val ringtone = runCatching {
                RingtoneManager.getRingtone(ctx.applicationContext, uri)
            }.getOrNull() ?: continue

            val played = runCatching {
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                ringtone.play()
            }.isSuccess

            if (played) {
                currentRingtone = ringtone
                handler.removeCallbacks(stopRunnable)
                handler.postDelayed(stopRunnable, maxMs)
                Log.d(TAG, "ringtone start uri=$uri maxMs=$maxMs playing=${ringtone.isPlaying}")
                return
            }
            runCatching { ringtone.stop() }
        }
        Log.e(TAG, "ringtone start failed, uri=$ringtoneUri")
    }

    fun stopRingtone(reason: String) {
        handler.removeCallbacks(stopRunnable)
        val ringtone = currentRingtone
        currentRingtone = null
        if (ringtone != null) {
            runCatching { ringtone.stop() }
            Log.d(TAG, "ringtone stop reason=$reason")
        }
    }

    private fun formatMillis(millis: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(millis))
}

/** 日程闹钟接收器：到点响铃 / 停止铃声（显式 PendingIntent，不需要 exported） */
class AgendaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AgendaScheduler.ACTION_FIRE -> {
                val id = intent.getLongExtra("id", 0L)
                val item = AgendaStore(context).load().firstOrNull { it.id == id }
                if (item == null) {
                    Log.e("AgendaDebug", "fire item not found id=$id")
                    return
                }
                AgendaScheduler.fire(context, item)
            }

            AgendaScheduler.ACTION_STOP -> {
                AgendaScheduler.stopRingtone("notification")
                val id = intent.getLongExtra("id", 0L)
                if (id > 0L) {
                    context.getSystemService(NotificationManager::class.java)
                        ?.cancel(AgendaScheduler.notificationId(id))
                }
            }
        }
    }
}
