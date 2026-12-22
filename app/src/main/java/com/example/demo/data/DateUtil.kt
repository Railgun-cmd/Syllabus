package com.example.demo.data

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * 日期权威工具：全部以「本地日期」的 epochDay 为单位（1970-01-01 为 0，每天 +1）。
 *
 * 通过 UTC 日历与本地日历按年月日互转，完全避免跨夏令时/跨时区的 1 小时偏移与整除截断问题。
 */
object DateUtil {

    private const val MILLIS_PER_DAY = 86_400_000L
    private val UTC: TimeZone = TimeZone.getTimeZone("UTC")

    /** 今天的本地 epochDay */
    fun today(): Long = epochDayOf(System.currentTimeMillis())

    /** 任意毫秒时间戳 -> 所在本地时区的 epochDay */
    fun epochDayOf(millis: Long): Long {
        val local = Calendar.getInstance().apply { timeInMillis = millis }
        return epochDayOfYmd(
            local.get(Calendar.YEAR),
            local.get(Calendar.MONTH) + 1,
            local.get(Calendar.DAY_OF_MONTH),
        )
    }

    /** (year, month 1..12, day 1..31) -> epochDay */
    fun epochDayOfYmd(year: Int, month: Int, day: Int): Long {
        val utc = Calendar.getInstance(UTC).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        return Math.floorDiv(utc.timeInMillis, MILLIS_PER_DAY)
    }

    /** 把 epochDay 还原成「本地 00:00:00.000」的 Calendar */
    fun calOf(epochDay: Long): Calendar {
        val utc = Calendar.getInstance(UTC).apply {
            timeInMillis = epochDay * MILLIS_PER_DAY
        }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, utc.get(Calendar.YEAR))
            set(Calendar.MONTH, utc.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utc.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    /** 1=周一 ... 7=周日 */
    fun dowOf(epochDay: Long): Int {
        // 1970-01-01 是周四 (4)，直接数学取模比构造 Calendar 更快且无时区误差
        return Math.floorMod(epochDay + 3L, 7L).toInt() + 1
    }

    /** 某天所在周的周一（epochDay） */
    fun mondayOf(epochDay: Long): Long = epochDay - (dowOf(epochDay) - 1).toLong()

    /**
     * 某天是第几周（1 开始）。
     *
     * 使用 floorDiv：开学日期之前的日期会得到 0 或负数，而不是被截断成第 1 周。
     * 未设置开学日期时返回 null。
     */
    fun weekOf(epochDay: Long, termStart: Long?): Int? {
        if (termStart == null) return null
        val normalizedStart = mondayOf(termStart)
        val diff = epochDay - normalizedStart
        return (Math.floorDiv(diff, 7L) + 1L).toInt()
    }

    /** 今天在页面中的当前周（clamp 到 1..maxWeek；未设开学日期返回 null） */
    fun currentWeekOf(termStart: Long?, maxWeek: Int = 25, todayEpochDay: Long = today()): Int? {
        val raw = weekOf(todayEpochDay, termStart) ?: return null
        return raw.coerceIn(1, maxOf(1, maxWeek))
    }

    /** 第 week 周的周一；未设置开学日期时以「本周」为第 1 周 */
    fun weekStartOf(termStart: Long?, week: Int, todayEpochDay: Long = today()): Long {
        val base = termStart?.let(::mondayOf) ?: mondayOf(todayEpochDay)
        return base + (week - 1) * 7L
    }

    fun monthOf(epochDay: Long): Int = calOf(epochDay).get(Calendar.MONTH) + 1

    fun dayOfMonthOf(epochDay: Long): Int = calOf(epochDay).get(Calendar.DAY_OF_MONTH)

    fun formatYmd(epochDay: Long): String {
        val c = calOf(epochDay)
        return String.format(
            Locale.CHINA,
            "%d/%02d/%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
        )
    }

    fun formatMd(epochDay: Long): String {
        val c = calOf(epochDay)
        return "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日"
    }

    /** 当前时间距今天 00:00 的分钟数（0..1439） */
    fun nowMinutesOfDay(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }
}
