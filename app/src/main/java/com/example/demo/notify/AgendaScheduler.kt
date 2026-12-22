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
import androidx.core.app.NotificationManagerCompat
import com.example.demo.MainActivity
import com.example.demo.R
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaStore
import com.example.demo.data.AgendaTime
import com.example.demo.data.ScheduleStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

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
    private const val REQUEST_CODE_BASE = 50_000
    private const val MAX_RING_MS = 30_000L
    private const val NO_NOTIFY_RING_MS = 4_000L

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

    /** 安全稳定地把任意正 Long id 映射到唯一通知 ID，兼容旧时间戳 ID */
    fun notificationId(id: Long): Int {
        val mixed = (id xor (id ushr 32)).toInt() and 0x0007_FFFF
        return NOTIFICATION_BASE + mixed
    }

    private fun fireRequestCode(id: Long): Int {
        val mixed = (id xor (id ushr 32)).toInt() and 0x0007_FFFF
        return REQUEST_CODE_BASE + mixed
    }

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
                return@forEach
            }
            val next = AgendaTime.nextOccurrenceMillis(item, termStart, now) ?: return@forEach
            scheduleAlarm(am, next, pi)
            Log.d(TAG, "reschedule id=${item.id} title=${item.title} at=${formatMillis(next)}")
        }
    }

    /** 取消某条日程的闹钟（删除时用；reschedule 看不到已删记录） */
    fun cancel(ctx: Context, id: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = firePendingIntent(ctx, id)
        runCatching { am.cancel(pi) }
        Log.d(TAG, "cancel id=$id")
    }

    /** 闹钟到点：通知 + 铃声 + 续排 */
    fun fire(ctx: Context, item: AgendaItem) {
        if (!item.enabled) return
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
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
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

        val canNotify = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        if (canNotify) {
            runCatching {
                ctx.getSystemService(NotificationManager::class.java)
                    ?.notify(notificationId(item.id), notification)
            }.onFailure { Log.e(TAG, "fire notify failed id=${item.id}", it) }
        }

        // 若通知权限关闭，没有「停止铃声」按钮，将铃声缩短至 4 秒避免用户无法关停
        val ringDuration = if (canNotify) MAX_RING_MS else NO_NOTIFY_RING_MS
        playRingtone(ctx, item.ringtone, ringDuration)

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
        val next = AgendaTime.nextOccurrenceMillis(
            item,
            termStart,
            System.currentTimeMillis() + 2_000L,
        ) ?: return
        scheduleAlarm(am, next, pi)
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
    }

    private fun firePendingIntent(ctx: Context, id: Long): PendingIntent {
        val intent = Intent(ctx, AgendaReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra("id", id)
        }
        return PendingIntent.getBroadcast(
            ctx,
            fireRequestCode(id),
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

    fun stopPreview() {
        stopRingtone("preview_dismiss")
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
                return
            }
            runCatching { ringtone.stop() }
        }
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

/** 日程闹钟接收器：到点响铃 / 停止铃声（使用 goAsync 避免主线程磁盘 I/O） */
class AgendaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val id = intent.getLongExtra("id", 0L)
        val appCtx = context.applicationContext
        val pending = goAsync()
        IO_EXECUTOR.execute {
            try {
                when (action) {
                    AgendaScheduler.ACTION_FIRE -> {
                        val item = AgendaStore(appCtx).load().firstOrNull { it.id == id }
                        if (item != null) {
                            AgendaScheduler.fire(appCtx, item)
                        }
                    }

                    AgendaScheduler.ACTION_STOP -> {
                        AgendaScheduler.stopRingtone("notification")
                        if (id > 0L) {
                            appCtx.getSystemService(NotificationManager::class.java)
                                ?.cancel(AgendaScheduler.notificationId(id))
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val IO_EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
