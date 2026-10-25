package com.example.demo.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.demo.MainActivity
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.data.ScheduleMeta
import com.example.demo.data.ScheduleStore
import java.util.Calendar

/** 日期小工具（本地时区安全） */
object DateUtil {
    fun zoneOff(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)
    }

    fun today(): Long {
        val c = Calendar.getInstance()
        val off = zoneOff()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return (c.timeInMillis + off) / 86_400_000L
    }

    fun calOf(epochDay: Long): Calendar {
        val c = Calendar.getInstance()
        c.timeInMillis = epochDay * 86_400_000L - zoneOff()
        return c
    }

    fun dowOf(epochDay: Long): Int {
        val d = calOf(epochDay).get(Calendar.DAY_OF_WEEK)
        return if (d == Calendar.SUNDAY) 7 else d - 1
    }

    fun weekOf(epochDay: Long, termStart: Long?): Int? {
        if (termStart == null) return null
        return (((epochDay - termStart) / 7) + 1).toInt()
    }
}

/** 通知栏：今日课程（常驻）+ 上课前 30 分钟提醒 */
object CourseNotify {
    private const val CH_TODAY = "today_courses"
    private const val CH_REMIND = "class_reminder"
    private const val ID_TODAY = 1001
    private const val ID_REMIND = 1002

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_TODAY, "今日课程", NotificationManager.IMPORTANCE_LOW).apply {
                description = "常驻显示今天的课程安排"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMIND, "上课提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "上课前 30 分钟提醒"
            }
        )
    }

    private fun openApp(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            ctx, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 今天的课（用于常驻通知） */
    fun todayCourses(courses: List<Course>, meta: ScheduleMeta?): List<Course> {
        val today = DateUtil.today()
        val dow = DateUtil.dowOf(today)
        val wk = DateUtil.weekOf(today, meta?.termStartEpochDay)
        return courses
            .filter { !it.isOther && it.day == dow && it.periodStart >= 1 && (wk == null || it.activeInWeek(wk)) }
            .sortedBy { it.periodStart }
    }

    fun showToday(ctx: Context, courses: List<Course>, meta: ScheduleMeta?) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val list = todayCourses(courses, meta)
        val text = if (list.isEmpty()) {
            "今天没有课，好好休息～"
        } else {
            list.joinToString("\n") { c ->
                val place = listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" ")
                "${ClassTime.start(c.periodStart)}  ${c.name}" + if (place.isNotBlank()) "  $place" else ""
            }
        }
        val n = NotificationCompat.Builder(ctx, CH_TODAY)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (list.isEmpty()) "今日课程" else "今日课程 ${list.size} 门")
            .setContentText(text.lineSequence().firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(ctx))
            .build()
        runCatching { nm.notify(ID_TODAY, n) }
    }

    fun showReminder(ctx: Context, name: String, place: String, time: String) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("还有 30 分钟上课")
            .setContentText("$name  $place".trim())
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    buildString {
                        append(name)
                        if (place.isNotBlank()) append("\n").append(place)
                        if (time.isNotBlank()) append("\n").append(time)
                    }
                )
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(openApp(ctx))
            .build()
        runCatching { nm.notify(ID_REMIND, n) }
    }
}

/** 排课提醒：为今天和明天的每节课，设置「上课前 30 分钟」的闹钟 */
object ReminderScheduler {
    const val ACTION_REMIND = "com.whale.schedule.REMIND"
    const val ACTION_REFRESH = "com.whale.schedule.REFRESH"

    fun reschedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val snap = runCatching { ScheduleStore(ctx).load() }.getOrNull()
        val courses = snap?.courses ?: emptyList()
        val meta = snap?.meta

        // 常驻通知一并刷新
        runCatching { CourseNotify.showToday(ctx, courses, meta) }

        val now = System.currentTimeMillis()
        for (dayOffset in 0..1) {
            val day = DateUtil.today() + dayOffset
            val dow = DateUtil.dowOf(day)
            val wk = DateUtil.weekOf(day, meta?.termStartEpochDay)
            courses.filter {
                !it.isOther && it.day == dow && it.periodStart >= 1 &&
                    (wk == null || it.activeInWeek(wk))
            }.sortedBy { it.periodStart }.forEachIndexed { idx, c ->
                val trigger = triggerAt(day, c.periodStart) ?: return@forEachIndexed
                if (trigger <= now) return@forEachIndexed
                val intent = Intent(ctx, ReminderReceiver::class.java).apply {
                    action = ACTION_REMIND
                    putExtra("name", c.name)
                    putExtra(
                        "place",
                        listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" "),
                    )
                    putExtra("time", "${ClassTime.start(c.periodStart)} - ${ClassTime.end(c.periodEnd)}")
                }
                val pi = PendingIntent.getBroadcast(
                    ctx, dayOffset * 100 + idx, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms()) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                    } else {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                    }
                }
            }
        }

        // 每天 00:05 自动续排（长期不开 App 也能继续提醒）
        val next = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val refresh = Intent(ctx, ReminderReceiver::class.java).apply { action = ACTION_REFRESH }
        val rpi = PendingIntent.getBroadcast(
            ctx, 9001, refresh,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, rpi) }
    }

    /** 上课前 30 分钟的时间戳 */
    private fun triggerAt(day: Long, period: Int): Long? {
        val start = ClassTime.start(period)
        if (start.isEmpty()) return null
        val parts = start.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val cal = DateUtil.calOf(day)
        cal.set(Calendar.HOUR_OF_DAY, h)
        cal.set(Calendar.MINUTE, m)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis - 30 * 60 * 1000L
    }
}

/** 接收闹钟：课前提醒 / 每日续排 / 开机重启 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ACTION_REMIND -> {
                CourseNotify.showReminder(
                    context,
                    intent.getStringExtra("name") ?: "课程",
                    intent.getStringExtra("place") ?: "",
                    intent.getStringExtra("time") ?: "",
                )
            }

            ReminderScheduler.ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            -> ReminderScheduler.reschedule(context)
        }
    }
}
