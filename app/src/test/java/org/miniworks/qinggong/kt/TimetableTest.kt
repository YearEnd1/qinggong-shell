package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.io.File
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class TimetableTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun importIsBoundedAndPreservesGoodData() {
        val sample = File("src/test/resources/timetable-sample.json").readText()
        val dir = folder.newFolder()
        val data = importTimetable(dir, sample.byteInputStream())!!
        assertTrue(data.sample)
        assertEquals(12, data.days.sumOf { it.size })
        for (bad in listOf("[]", "{}", sample.replace("高等数学", ""), sample + " ".repeat(524288))) {
            assertNull(importTimetable(dir, bad.byteInputStream()))
            assertEquals(sample, File(dir, "timetable.json").readText())
        }
    }

    @Test fun timeIndicatorHonorsLateClassesAndBreaks() {
        assertNull(table.timeLineRow(LocalTime.of(8, 0)))
        assertEquals(1f, table.timeLineRow(LocalTime.of(8, 52)))
        assertEquals(10.33333f, table.timeLineRow(LocalTime.of(20, 45))!!, .001f)
        assertNull(table.timeLineRow(LocalTime.of(21, 16)))
        assertNull(table.copy(maxPeriod = 4).timeLineRow(LocalTime.of(14, 35)))
    }

    @Test fun cancelledSaveLeavesOriginalIntact() {
        val dir = folder.newFolder()
        val file = File(dir, "timetable.json")
        file.writeText("original")
        val sample = File("src/test/resources/timetable-sample.json")
        try {
            sample.inputStream().use { input ->
                importTimetable(dir, input) { throw java.util.concurrent.CancellationException() }
            }
            fail("Expected cancellation")
        } catch (_: java.util.concurrent.CancellationException) {
            assertEquals("original", file.readText())
            assertEquals(listOf(file), dir.listFiles()!!.toList())
        }
    }

    @Test fun partialOverlapSplitsOnlySharedPeriod() {
        val first = table.days.first().first()
        val second = first.copy(name = "英语", periods = listOf(2, 3))
        val blocks = courseBlocks(listOf(first, second))
        assertEquals(listOf(1..1, 2..2, 3..3), blocks.map { it.periods })
        assertEquals(listOf(first, second), blocks[1].courses)
        assertEquals(2..3, second.spanAt(2))
    }

    @Test fun gapBetweenClassesIsNotInSession() {
        val course = table.days.first().first().copy(periods = listOf(1, 2, 5, 6))
        val data = table.copy(days = listOf(listOf(course)) + table.days.drop(1))
        val next = data.nextClass(LocalDateTime.parse("2026-03-16T11:00"))!!
        assertEquals("今天", next.label)
        assertEquals(LocalTime.of(14, 30), next.start)
    }

    private val table = decodeTimetable("""{
        "xn":"2026","xq":"1","zc":3,"maxzc":20,"maxjc":12,"qssj":"2026-03-16","jssj":"2026-03-22","fetched_at":0,
        "sections":[{"jc":1,"time":"08:05-08:50"},{"jc":2,"time":"25:10-25:30"},{"jc":11,"time":"20:30-21:15"}],
        "week1":[{"kcmc":"数学","rkjs":"T","skdd":"东一楼[东一楼318]","xq":"1","jcdm":"1-2","skzs":"1-8周(单)，10","dsz":"","beginTime":""}],
        "week2":[{"kcmc":"英语","jcdm":"3,4","skzs":"1-20","dsz":"双周","beginTime":"10:05:00"}],
        "week3":[],"week4":[],"week5":[],"week6":[],"week7":[]
    }""")!!

    @Test fun sectionOverrides() {
        assertEquals(12, SECTION_TIMES.size)
        assertEquals("08:05-08:50", table.time(1))
        assertEquals("08:55-09:40", table.time(2))
        assertEquals("20:30-21:15", table.time(11))
        assertNull(decodeTimetable("{}"))
    }

    @Test fun weekRollsBothWays() {
        assertEquals(2, table.currentWeek(LocalDate.parse("2026-03-15")))
        assertEquals(4, table.currentWeek(LocalDate.parse("2026-03-23")))
    }

    @Test fun parityAndPeriods() {
        assertEquals(listOf(1, 2), table.courseOn(3, 1).single().periods)
        assertTrue(table.courseOn(4, 1).isEmpty())
        assertTrue(table.courseOn(3, 2).isEmpty())
        assertEquals("英语", table.courseOn(4, 2).single().name)
        assertTrue(table.courseOn(21, 1).isEmpty())
    }

    @Test fun nextClassAcrossMidnight() {
        assertEquals("明天第一节", table.nextClass(LocalDateTime.parse("2026-03-15T22:00"))?.label)
        assertEquals("正在上", table.nextClass(LocalDateTime.parse("2026-03-16T08:40"))?.label)
        assertNull(table.nextClass(LocalDateTime.parse("2026-03-16T09:40")))
    }
}
