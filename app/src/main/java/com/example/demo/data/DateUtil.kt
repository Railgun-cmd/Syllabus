package com.example.demo.data

import java.util.Calendar

/**
 * 日期小工具：全部以「本地日期」的 epochDay 为单位。
 *
 * epochDay 的定义与 [java.time.LocalDate.toEpochDay] 一致：
 * 1970-01-01 为 0，每天 +1。这样跨时区、跨夏令时都不会把日期算偏一天。
 */
object DateUtil {

    /** 当前时区相对 UTC 的偏移（毫秒） */
    fun zoneOff(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)
    }

    /** 今天的本地 epochDay */
    fun today(): Long {
        val c = Calendar.getInstance()
        val off = zoneOff()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return (c.timeInMillis + off) / 86_400_000L
    }

    /** 任意毫秒时间戳 -> 本地 epochDay */
    fun epochDayOf(millis: Long): Long = (millis + zoneOff()) / 86_400_000L

    /** 把 epochDay 还原成「本地 0 点」的 Calendar */
    fun calOf(epochDay: Long): Calendar {
        val c = Calendar.getInstance()
        c.timeInMillis = epochDay * 86_400_000L - zoneOff()
        return c
    }

    /** 1=周一 ... 7=周日 */
    fun dowOf(epochDay: Long): Int {
        val d = calOf(epochDay).get(Calendar.DAY_OF_WEEK)
        return if (d == Calendar.SUNDAY) 7 else d - 1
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
        val diff = epochDay - termStart
        return (Math.floorDiv(diff, 7L) + 1L).toInt()
    }

    /** 第 week 周的周一；未设置开学日期时以「本周」为第 1 周 */
    fun weekStartOf(termStart: Long?, week: Int): Long {
        val base = termStart ?: mondayOf(today())
        return base + (week - 1) * 7L
    }
}
