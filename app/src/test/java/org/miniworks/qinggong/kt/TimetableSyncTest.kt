package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TimetableSyncTest {
    private val sample = File("src/test/resources/timetable-sample.json").readText()

    @Test fun onlyDedicatedPageIsEligible() {
        assertTrue(isSchedulePage("https://jwh5.zzuli.edu.cn/kingoh5/xiqueer/index.html#home"))
        assertFalse(isSchedulePage("https://jwh5.zzuli.edu.cn.example.org/kingoh5/xiqueer/"))
        assertFalse(isSchedulePage("http://jwh5.zzuli.edu.cn/kingoh5/xiqueer/"))
        assertFalse(isSchedulePage(TEACHING_ENTRY))
        assertFalse(isSchedulePage(CAS))
        assertFalse(isSchedulePage(null))
    }

    @Test fun onlyFieldsNeededForTheTimetableSurvive() {
        val page = sample.replace("\"xn\":", "\"extra\":123,\"xn\":")
            .replace("\"rkjs\":", "\"extra\":456,\"rkjs\":")
        val data = schedulePayload(page, 101L)!!
        assertFalse(data.contains("extra"))
        val table = decodeTimetable(data)!!
        assertEquals(101L, table.syncedAt)
        assertEquals(12, table.days.sumOf { it.size })
        assertEquals("高等数学", table.days.first().first().name)
    }

    @Test fun rejectFailureAndTruncatedWeeks() {
        assertNull(schedulePayload("""{"error":true}""", 1L))
        assertNull(schedulePayload(sample.replace("week7", "omitted"), 1L))
        assertNull(schedulePayload(sample + " ".repeat(MAX_TABLE_BYTES), 1L))
    }
}
