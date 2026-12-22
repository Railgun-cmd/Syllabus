package com.example.demo

import com.example.demo.data.ClassTime
import com.example.demo.data.DateUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class DateUtilTest {

    private var savedTz: TimeZone? = null

    @Before
    fun setUp() {
        savedTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    }

    @After
    fun tearDown() {
        savedTz?.let(TimeZone::setDefault)
    }

    @Test
    fun epochDayAndCalendarRoundTrip() {
        val day = DateUtil.epochDayOfYmd(2026, 10, 26) // Monday
        assertEquals(1, DateUtil.dowOf(day))
        assertEquals(day, DateUtil.mondayOf(day))
        assertEquals(10, DateUtil.monthOf(day))
        assertEquals(26, DateUtil.dayOfMonthOf(day))
        assertEquals("2026/10/26", DateUtil.formatYmd(day))
    }

    @Test
    fun mondayOfNormalizesAnyWeekday() {
        val mon = DateUtil.epochDayOfYmd(2026, 10, 26)
        for (offset in 0L..6L) {
            assertEquals(mon, DateUtil.mondayOf(mon + offset))
            assertEquals((offset + 1).toInt(), DateUtil.dowOf(mon + offset))
        }
    }

    @Test
    fun weekOfUsesFloorDivForPreTermDates() {
        val termStart = DateUtil.epochDayOfYmd(2026, 9, 7) // Monday
        // 1~6 days before term start MUST be week 0, NOT week 1
        assertEquals(0, DateUtil.weekOf(termStart - 1, termStart))
        assertEquals(0, DateUtil.weekOf(termStart - 6, termStart))
        assertEquals(0, DateUtil.weekOf(termStart - 7, termStart))
        assertEquals(-1, DateUtil.weekOf(termStart - 8, termStart))
        assertEquals(1, DateUtil.weekOf(termStart, termStart))
        assertEquals(1, DateUtil.weekOf(termStart + 6, termStart))
        assertEquals(2, DateUtil.weekOf(termStart + 7, termStart))
    }

    @Test
    fun weekOfNormalizesNonMondayTermStart() {
        val wed = DateUtil.epochDayOfYmd(2026, 9, 9) // Wednesday
        val mon = DateUtil.epochDayOfYmd(2026, 9, 7) // Monday of same week
        assertEquals(1, DateUtil.weekOf(mon, wed))
        assertEquals(1, DateUtil.weekOf(wed, wed))
        assertEquals(mon, DateUtil.weekStartOf(wed, 1))
    }

    @Test
    fun currentTimeGridPositionTracksClassesAndBreaks() {
        assertNull(ClassTime.currentTimeGridPosition(8 * 60 + 19))
        assertEquals(0f, ClassTime.currentTimeGridPosition(8 * 60 + 20)!!, 0.001f)
        // 09:08 is in break between period 1 and 2 -> snaps to line 1.0
        assertEquals(1f, ClassTime.currentTimeGridPosition(9 * 60 + 8)!!, 0.001f)
        // Midpoint of period 1 (08:20..09:05 = 45m -> 08:42..43)
        val mid = ClassTime.currentTimeGridPosition(8 * 60 + 42)!!
        assertTrue(mid > 0.45f && mid < 0.55f)
        assertNull(ClassTime.currentTimeGridPosition(20 * 60 + 36))
    }

    @Test
    fun classTimeClampsOutOfRangeEndPeriod() {
        assertEquals("19:00", ClassTime.start(9))
        assertEquals("20:35", ClassTime.end(10))
        // Period 11+ (e.g. 9-11节 evening class) must never return empty string
        assertEquals("20:35", ClassTime.end(11))
        assertEquals("", ClassTime.end(0))
    }
}
