package com.example.demo.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.demo.MainActivity
import com.example.demo.R
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.data.DateUtil
import com.example.demo.data.ScheduleMeta
import com.example.demo.data.ScheduleStore
import com.example.demo.widget.ScheduleWidgetProvider
import java.util.Calendar
import java.util.concurrent.Executors

/** 通知栏：今日课程（常驻）+ 上课前 30 分钟提醒 */
object CourseNotify {
    private const val CH_TODAY = "today_courses"
    private const val CH_REMIND = "class_reminder"
    private const val ID_TODAY = 1001
    private const val ID_REMIND_BASE = 2000

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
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
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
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
            .filter {
                !it.isOther && it.day == dow && it.periodStart >= 1 &&
                    (wk == null || it.activeInWeek(wk))
            }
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
            .setSmallIcon(R.drawable.ic_calendar)
            .setContentTitle(if (list.isEmpty()) "今日课程" else "今日课程 · ${list.size} 门")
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

    fun showReminder(ctx: Context, slot: Int, name: String, place: String, time: String) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_calendar)
            .setContentTitle("还有 30 分钟上课 · $name")
            .setContentText(listOf(time, place).filter { it.isNotBlank() }.joinToString(" · "))
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    buildString {
                        append(name)
                        if (place.isNotBlank()) append("\n地点：").append(place)
                        if (time.isNotBlank()) append("\n时间：").append(time)
                    }
                )
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(openApp(ctx))
            .build()
        // 独立通知 ID，避免同时间两门课互相覆盖
        runCatching { nm.notify(ID_REMIND_BASE + (slot and 0x3FF), n) }
    }
}

/** 排课提醒：为今天和明天的每节课，设置「上课前 30 分钟」的闹钟 */
object ReminderScheduler {
    const val ACTION_REMIND = "com.whale.schedule.REMIND"
    const val ACTION_REFRESH = "com.whale.schedule.REFRESH"
    private const val MAX_SLOTS_PER_DAY = 24

    fun reschedule(ctx: Context) {
        // 日程的闹钟与课程提醒共用「每天 00:05 续排」这一次刷新
        runCatching { AgendaScheduler.reschedule(ctx) }

        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val snap = runCatching { ScheduleStore(ctx).load() }.getOrNull()
        val courses = snap?.courses ?: emptyList()
        val meta = snap?.meta

        // 先取消旧的所有课程提醒槽位，避免删课/清空课表后旧闹钟残留触发
        cancelAllCourseAlarms(ctx, am)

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
            }.sortedBy { it.periodStart }
                .take(MAX_SLOTS_PER_DAY)
                .forEachIndexed { idx, c ->
                    val trigger = triggerAt(day, c.periodStart) ?: return@forEachIndexed
                    if (trigger <= now) return@forEachIndexed
                    val slot = dayOffset * 100 + idx
                    val intent = Intent(ctx, ReminderReceiver::class.java).apply {
                        action = ACTION_REMIND
                        putExtra("slot", slot)
                        putExtra("name", c.name)
                        putExtra(
                            "place",
                            listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" "),
                        )
                        putExtra("time", "${ClassTime.start(c.periodStart)} - ${ClassTime.end(c.periodEnd)}")
                    }
                    val pi = PendingIntent.getBroadcast(
                        ctx, slot, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms()) {
                            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                        } else {
                            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                        }
                    }
                }
        }

        // 每天 00:05 自动续排（长期不开 App 也能继续提醒并刷新小组件）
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

    private fun cancelAllCourseAlarms(ctx: Context, am: AlarmManager) {
        val baseIntent = Intent(ctx, ReminderReceiver::class.java).apply { action = ACTION_REMIND }
        for (dayOffset in 0..1) {
            for (idx in 0 until MAX_SLOTS_PER_DAY) {
                val pi = PendingIntent.getBroadcast(
                    ctx,
                    dayOffset * 100 + idx,
                    baseIntent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                )
                if (pi != null) {
                    runCatching { am.cancel(pi) }
                    pi.cancel()
                }
            }
        }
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

/** 接收闹钟：课前提醒 / 每日续排 / 开机重启（使用 goAsync 避免主线程磁盘 I/O） */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appCtx = context.applicationContext
        val pending = goAsync()
        IO_EXECUTOR.execute {
            try {
                when (action) {
                    ReminderScheduler.ACTION_REMIND -> {
                        CourseNotify.showReminder(
                            appCtx,
                            intent.getIntExtra("slot", 0),
                            intent.getStringExtra("name") ?: "课程",
                            intent.getStringExtra("place") ?: "",
                            intent.getStringExtra("time") ?: "",
                        )
                    }

                    ReminderScheduler.ACTION_REFRESH,
                    Intent.ACTION_BOOT_COMPLETED,
                    -> {
                        ReminderScheduler.reschedule(appCtx)
                        runCatching { ScheduleWidgetProvider.refresh(appCtx) }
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
