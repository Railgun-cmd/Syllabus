package com.example.demo

import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaRepeat
import com.example.demo.data.AgendaTime
import com.example.demo.data.DateUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

/**
 * 日程日期逻辑的纯 JVM 测试：
 * 单双周、自由分钟、下一次提醒、保存前顺延。
 */
class AgendaTimeTest {

    private lateinit var oldTimeZone: TimeZone
    private val termStart = LocalDate.of(2026, 8, 31).toEpochDay() // 周一，第 1 周

    @Before
    fun setUp() {
        oldTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(oldTimeZone)
    }

    private fun item(
        start: LocalDate,
        minute: Int = 8 * 60,
        repeat: AgendaRepeat = AgendaRepeat.ONCE,
        enabled: Boolean = true,
    ) = AgendaItem(
        id = 1,
        title = "测试日程",
        startEpochDay = start.toEpochDay(),
        minuteOfDay = minute,
        durationMinutes = 60,
        repeat = repeat,
        enabled = enabled,
    )

    @Test
    fun onceOnlyOccursOnStartDate() {
        val a = item(LocalDate.of(2026, 9, 7), repeat = AgendaRepeat.ONCE)
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 7).toEpochDay(), termStart))
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 14).toEpochDay(), termStart))
    }

    @Test
    fun weeklyRepeatsEverySevenDays() {
        val a = item(LocalDate.of(2026, 8, 31), repeat = AgendaRepeat.WEEKLY)
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 8, 31).toEpochDay(), termStart))
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 7).toEpochDay(), termStart))
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 8).toEpochDay(), termStart))
    }

    @Test
    fun oddWeekSkipsEvenWeeks() {
        val a = item(LocalDate.of(2026, 8, 31), repeat = AgendaRepeat.ODD)
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 8, 31).toEpochDay(), termStart))
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 7).toEpochDay(), termStart))
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 14).toEpochDay(), termStart))
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 21).toEpochDay(), termStart))
    }

    @Test
    fun evenWeekSkipsOddWeeks() {
        val a = item(LocalDate.of(2026, 9, 7), repeat = AgendaRepeat.EVEN)
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 8, 31).toEpochDay(), termStart))
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 7).toEpochDay(), termStart))
        assertFalse(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 14).toEpochDay(), termStart))
        assertTrue(AgendaTime.occursOn(a, LocalDate.of(2026, 9, 21).toEpochDay(), termStart))
    }

    @Test
    fun oddWeekAlignsWhenPickedDateIsEvenWeek() {
        val pickedEvenWeek = item(
            LocalDate.of(2026, 9, 7), // 第 2 周（双周）
            minute = 9 * 60 + 30,
            repeat = AgendaRepeat.ODD,
        )
        val now = AgendaTime.millisAt(LocalDate.of(2026, 9, 8).toEpochDay(), 0)
        val normalized = AgendaTime.normalizeForSave(pickedEvenWeek, termStart, now)
        assertNotNull(normalized)
        assertEquals(
            LocalDate.of(2026, 9, 14).toEpochDay(), // 顺延到第 3 周（单周）
            normalized!!.startEpochDay,
        )
        assertEquals(9 * 60 + 30, normalized.minuteOfDay)
    }

    @Test
    fun oddWithoutTermStartStartsThisWeek() {
        val today = DateUtil.today()
        val a = AgendaItem(
            id = 1,
            title = "单周",
            startEpochDay = today,
            minuteOfDay = 17 * 60,
            repeat = AgendaRepeat.ODD,
        )
        val normalized = AgendaTime.normalizeForSave(
            a,
            termStart = null,
            nowMillis = AgendaTime.millisAt(today, 0),
        )
        assertNotNull(normalized)
        assertEquals(today, normalized!!.startEpochDay)
    }

    @Test
    fun evenWithoutTermStartStartsNextWeek() {
        val today = DateUtil.today()
        val a = AgendaItem(
            id = 1,
            title = "双周",
            startEpochDay = today,
            minuteOfDay = 17 * 60,
            repeat = AgendaRepeat.EVEN,
        )
        val normalized = AgendaTime.normalizeForSave(
            a,
            termStart = null,
            nowMillis = AgendaTime.millisAt(today, 0),
        )
        assertNotNull(normalized)
        assertEquals(today + 7L, normalized!!.startEpochDay)
    }

    @Test
    fun evenWithPassedTimeStillStartsNextWeek() {
        val today = DateUtil.today()
        val a = AgendaItem(
            id = 1,
            title = "双周-时间已过",
            startEpochDay = today,
            minuteOfDay = 17 * 60,
            repeat = AgendaRepeat.EVEN,
        )
        val normalized = AgendaTime.normalizeForSave(
            a,
            termStart = null,
            nowMillis = AgendaTime.millisAt(today, 18 * 60),
        )
        assertNotNull(normalized)
        // 双周应落在下一周（第 2 周），而不是跳过到第 4 周
        assertEquals(today + 7L, normalized!!.startEpochDay)
    }

    @Test
    fun oddWithPassedTimeStartsWeekThree() {
        val today = DateUtil.today()
        val a = AgendaItem(
            id = 1,
            title = "单周-时间已过",
            startEpochDay = today,
            minuteOfDay = 17 * 60,
            repeat = AgendaRepeat.ODD,
        )
        val normalized = AgendaTime.normalizeForSave(
            a,
            termStart = null,
            nowMillis = AgendaTime.millisAt(today, 18 * 60),
        )
        assertNotNull(normalized)
        assertEquals(today + 14L, normalized!!.startEpochDay)
    }

    @Test
    fun weeklyPastTimeMovesToNextWeek() {
        val a = item(
            LocalDate.of(2026, 8, 31),
            minute = 8 * 60,
            repeat = AgendaRepeat.WEEKLY,
        )
        val now = AgendaTime.millisAt(LocalDate.of(2026, 9, 1).toEpochDay(), 12 * 60)
        val next = AgendaTime.nextOccurrenceMillis(a, termStart, now)
        assertNotNull(next)
        assertEquals(
            AgendaTime.millisAt(LocalDate.of(2026, 9, 7).toEpochDay(), 8 * 60),
            next,
        )
    }

    @Test
    fun oddWeekNextOccurrenceSkipsEvenWeek() {
        val a = item(
            LocalDate.of(2026, 8, 31),
            minute = 8 * 60,
            repeat = AgendaRepeat.ODD,
        )
        val now = AgendaTime.millisAt(LocalDate.of(2026, 9, 1).toEpochDay(), 12 * 60)
        val next = AgendaTime.nextOccurrenceMillis(a, termStart, now)
        assertNotNull(next)
        assertEquals(
            AgendaTime.millisAt(LocalDate.of(2026, 9, 14).toEpochDay(), 8 * 60),
            next,
        )
    }

    @Test
    fun onceInPastIsRejected() {
        val a = item(LocalDate.of(2026, 8, 31), repeat = AgendaRepeat.ONCE)
        val now = AgendaTime.millisAt(LocalDate.of(2026, 9, 1).toEpochDay(), 0)
        assertNull(AgendaTime.normalizeForSave(a, termStart, now))
    }

    @Test
    fun freeMinuteIsKeptExactly() {
        val epochDay = LocalDate.of(2026, 9, 7).toEpochDay()
        val millis = AgendaTime.millisAt(epochDay, 12 * 60 + 37)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        assertEquals(12, cal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(37, cal.get(java.util.Calendar.MINUTE))
    }

    @Test
    fun periodMappingHandlesClassesAndGaps() {
        assertEquals(1, AgendaTime.periodOf(8 * 60 + 20))
        assertEquals(1, AgendaTime.periodOf(9 * 60 + 5))
        assertEquals(2, AgendaTime.periodOf(9 * 60 + 7)) // 课间 -> 下一节
        assertEquals(5, AgendaTime.periodOf(12 * 60 + 37)) // 午休 -> 下午第一节
        assertEquals(10, AgendaTime.periodOf(20 * 60 + 35))
        assertEquals(10, AgendaTime.periodOf(23 * 60))
    }

    @Test
    fun agendaBlockDoesNotSpanGaps() {
        val afternoon = item(
            LocalDate.of(2026, 9, 7),
            minute = 16 * 60 + 5,
            repeat = AgendaRepeat.ONCE,
        ).copy(durationMinutes = 60)
        assertEquals(7, AgendaTime.startPeriod(afternoon))
        assertEquals(8, AgendaTime.endPeriod(afternoon))

        val afterClass = item(
            LocalDate.of(2026, 9, 7),
            minute = 17 * 60,
            repeat = AgendaRepeat.ONCE,
        ).copy(durationMinutes = 60)
        assertEquals(8, AgendaTime.startPeriod(afterClass))
        assertEquals(8, AgendaTime.endPeriod(afterClass))
    }

    @Test
    fun durationLabelIsReadable() {
        assertEquals("30分钟", AgendaTime.durationLabel(30))
        assertEquals("1小时", AgendaTime.durationLabel(60))
        assertEquals("1小时30分", AgendaTime.durationLabel(90))
        assertEquals("2小时", AgendaTime.durationLabel(120))
    }
}
