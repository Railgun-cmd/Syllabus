package com.example.demo

import com.example.demo.data.Course
import com.example.demo.data.PdfScheduleParser
import com.example.demo.data.withUniqueIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseAndParserTest {

    @Test
    fun courseActiveInWeekRespectsRangeAndParity() {
        val oddCourse = Course(name = "高数", weekStart = 1, weekEnd = 16, parity = "单周")
        assertFalse(oddCourse.activeInWeek(0))
        assertTrue(oddCourse.activeInWeek(1))
        assertFalse(oddCourse.activeInWeek(2))
        assertTrue(oddCourse.activeInWeek(15))
        assertFalse(oddCourse.activeInWeek(17))
    }

    @Test
    fun colorHashIsAlwaysNonNegative() {
        val c = Course(name = "polygenelubricants") // famous String with Int.MIN_VALUE hashCode
        assertTrue(c.colorHash() >= 0)
    }

    @Test
    fun withUniqueIdsFixesDuplicateAndZeroIds() {
        val list = listOf(
            Course(id = 0, name = "A"),
            Course(id = 0, name = "B"),
            Course(id = 2, name = "C"),
            Course(id = 2, name = "D"),
        ).withUniqueIds()
        assertEquals(4, list.map { it.id }.toSet().size)
        assertTrue(list.all { it.id > 0 })
    }

    @Test
    fun pdfParserHandlesSingleWeekAndMultiSegmentWeeks() {
        val segs = PdfScheduleParser.parseWeekSegments("(1-2节)1-3周,5周,7-15周(单)/校区:长清湖/场地:文渊楼A101")
        assertEquals(3, segs.size)
        assertEquals(Triple(1, 3, ""), segs[0])
        assertEquals(Triple(5, 5, ""), segs[1])
        assertEquals(Triple(7, 15, "单周"), segs[2])
    }

    @Test
    fun pdfParserBuildsCoursesWithFullWidthColonAndSkipsGhostPeriod() {
        val detail = "(3-4节)1-16周(双)/校区：长清湖/场地：文渊楼B202/教师：张老师/教学班：(2026-2027-1)-001/学分：3.0"
        val courses = PdfScheduleParser.buildCoursesFromText("★大学物理", 2, detail)
        assertEquals(1, courses.size)
        val c = courses[0]
        assertEquals("大学物理", c.name)
        assertEquals("理论", c.type)
        assertEquals(2, c.day)
        assertEquals(3, c.periodStart)
        assertEquals(4, c.periodEnd)
        assertEquals("双周", c.parity)
        assertEquals("长清湖", c.campus)
        assertEquals("文渊楼B202", c.room)
        assertEquals("张老师", c.teacher)
        assertEquals("3.0", c.credits)

        // Missing period -> filtered out instead of creating an invisible ghost course
        val ghost = PdfScheduleParser.buildCoursesFromText("异常碎片", 1, "1-16周/校区:长清湖")
        assertTrue(ghost.isEmpty())
    }
}
