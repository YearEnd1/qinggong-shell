package org.miniworks.qinggong.kt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

// Rust only supplies defaults for periods 1–10. Later times come from sections in the cache.
val SECTION_TIMES = listOf(
    "08:00-08:45", "08:55-09:40", "10:00-10:45", "10:55-11:40",
    "14:30-15:15", "15:25-16:10", "16:30-17:15", "17:25-18:10",
    "18:30-19:15", "19:25-20:10", null, null
)

data class Course(
    val name: String, val room: String, val teacher: String, val periods: List<Int>,
    val weeks: Set<Int>, val parity: String, val begin: LocalTime?, val code: String = ""
) {
    val colorIndex get() = Math.floorMod(code.ifBlank { name }.hashCode(), 8)

    fun spanAt(period: Int): IntRange {
        var first = period
        var last = period
        while (first - 1 in periods) first--
        while (last + 1 in periods) last++
        return first..last
    }
}

internal data class CourseBlock(val periods: IntRange, val courses: List<Course>)

// Merge adjacent cells only while their occupants match, including partial overlaps.
internal fun courseBlocks(courses: List<Course>): List<CourseBlock> = buildList {
    for (period in courses.flatMap { it.periods }.toSortedSet()) {
        val occupants = courses.filter { period in it.periods }
        val previous = lastOrNull()
        if (previous != null && previous.periods.last + 1 == period && previous.courses == occupants) {
            this[lastIndex] = previous.copy(periods = previous.periods.first..period)
        } else add(CourseBlock(period..period, occupants))
    }
}

internal fun Timetable?.sectionTime(period: Int) =
    this?.time(period) ?: SECTION_TIMES.getOrNull(period - 1)

// Each class occupies one row. During breaks the clock rests on the shared edge.
internal fun Timetable?.timeLineRow(now: LocalTime): Float? {
    val minute = now.truncatedTo(ChronoUnit.MINUTES)
    var edge: Float? = null
    for (period in 1..(this?.maxPeriod ?: SECTION_TIMES.size)) {
        val time = sectionTime(period) ?: continue
        val start = time.substringBefore('-').clock() ?: continue
        val end = time.substringAfter('-').clock() ?: continue
        if (minute < start) return edge
        if (minute <= end) {
            return period - 1 + ChronoUnit.MINUTES.between(start, minute).toFloat() /
                ChronoUnit.MINUTES.between(start, end)
        }
        edge = period.toFloat()
    }
    return null
}

data class Timetable(
    val baseWeek: Int, val maxWeek: Int, val start: LocalDate?, val days: List<List<Course>>,
    val sections: Map<Int, String>, val maxPeriod: Int, val sample: Boolean = false,
    val syncedAt: Long? = null
) {
    fun time(period: Int) = sections[period] ?: SECTION_TIMES.getOrNull(period - 1)

    fun currentWeek(date: LocalDate = LocalDate.now()): Int =
        baseWeek + (start?.let { Math.floorDiv(ChronoUnit.DAYS.between(it, date), 7L).toInt() } ?: 0)

    fun courseOn(week: Int, day: Int): List<Course> {
        if (week !in 1..maxWeek || day !in 1..7) return emptyList()
        return days[day - 1].filter {
            week in it.weeks && when (it.parity) {
                "1", "单", "单周" -> week % 2 == 1
                "2", "双", "双周" -> week % 2 == 0
                else -> true
            }
        }.sortedBy { it.periods.firstOrNull() ?: Int.MAX_VALUE }
    }

    fun nextClass(now: LocalDateTime): NextClass? {
        val current = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)
        for (offset in 0L..1L) {
            val date = now.toLocalDate().plusDays(offset)
            val classes = courseOn(currentWeek(date), date.dayOfWeek.value).flatMap { course ->
                course.periods.filter { it - 1 !in course.periods }.mapNotNull { first ->
                    val start = course.begin?.takeIf { first == course.periods.first() }
                        ?: time(first)?.substringBefore('-')?.clock() ?: return@mapNotNull null
                    val end = time(course.spanAt(first).last)?.substringAfter('-')?.clock() ?: start
                    Triple(start, end, course)
                }
            }.sortedBy { it.first }
            for ((start, end, course) in classes) {
                val label = when {
                    offset == 1L -> "明天第一节"
                    current >= start && current < end -> "正在上"
                    current > start -> continue
                    else -> "今天"
                }
                return NextClass(course, start, label)
            }
        }
        return null
    }
}

data class NextClass(val course: Course, val start: LocalTime, val label: String)

private fun String.clock(): LocalTime? = try {
    LocalTime.parse(this).truncatedTo(ChronoUnit.MINUTES)
} catch (_: DateTimeParseException) {
    null
}

private fun numbers(text: String, limit: Int): Set<Int> = buildSet {
    for (part in text.split(',', '，', '、')) {
        val range = part.trim().filterNot { it in "周 ()（）单双" }
        val first = range.substringBefore('-').toIntOrNull() ?: continue
        val last = range.substringAfter('-').toIntOrNull() ?: continue
        if (first < 1 || last > limit) continue
        for (n in first..last) {
            if ('单' in part && n % 2 == 0 || '双' in part && n % 2 == 1) continue
            add(n)
        }
    }
}

private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun decodeTimetable(raw: String): Timetable? = try {
    val root = Json.parseToJsonElement(raw).jsonObject
    val maxWeek = root.text("maxzc").toInt().also { require(it in 1..366) }
    val maxPeriod = root.text("maxjc").toInt().also { require(it in 1..64) }
    val week = root.text("zc").toInt().also { require(it in 1..maxWeek) }
    val date = try { LocalDate.parse(root.text("qssj")) } catch (_: DateTimeParseException) { null }
    val sections = buildMap {
        for (entry in root["sections"]?.jsonArray.orEmpty()) {
            val period = entry.jsonObject.text("jc").toIntOrNull() ?: continue
            val time = entry.jsonObject.text("time")
            val start = time.substringBefore('-').clock() ?: continue
            val end = time.substringAfter('-').clock() ?: continue
            if (period in 1..maxPeriod && start < end) put(period, time)
        }
    }
    var remaining = 512
    val days = (1..7).map { day ->
        val rows = requireNotNull(root["week$day"]).jsonArray
        remaining -= rows.size
        require(remaining >= 0)
        rows.map { item ->
            val row = item.jsonObject
            val periods = numbers(row.text("jcdm"), maxPeriod).ifEmpty { numbers(row.text("jcxx"), maxPeriod) }
            Course(row.text("kcmc"), row.text("skdd"), row.text("rkjs"), periods.sorted(),
                numbers(row.text("skzs"), 366), row.text("dsz"), row.text("beginTime").clock(),
                row.text("kcdm"))
        }
    }
    // The existing T74 fixture predates an explicit sample flag.
    val sample = root.text("fetched_at") == "0" && days.flatten().map { it.code } == (1..12).map { "S$it" }
    Timetable(week, maxWeek, date, days, sections, maxPeriod, sample,
        root.text("syncedAt").toLongOrNull()?.takeIf { it > 0 })
} catch (_: IllegalArgumentException) {
    null
}

internal const val MAX_TABLE_BYTES = 512 * 1024

private fun InputStream.readTable(): String? {
    val data = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (data.size() + count > MAX_TABLE_BYTES) return null
        data.write(buffer, 0, count)
    }
    return data.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

// Validate the entire selection before replacing the last working file.
internal fun importTimetable(files: File, stream: InputStream, beforeCommit: () -> Unit = {}): Timetable? {
    val raw = stream.readTable() ?: return null
    val table = decodeTimetable(raw) ?: return null
    val courses = table.days.flatten()
    if (courses.isEmpty() || courses.any { it.name.isBlank() || it.periods.isEmpty() ||
            it.weeks.none { w -> w in 1..table.maxWeek } }) return null
    val tmp = File.createTempFile("timetable", ".tmp", files)
    try {
        tmp.writeText(raw)
        beforeCommit()
        Files.move(tmp.toPath(), File(files, "timetable.json").toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        tmp.delete()
    }
    return table
}

suspend fun loadTimetable(files: File): Timetable? = withContext(Dispatchers.IO) {
    try {
        File(files, "timetable.json").inputStream().use { it.readTable()?.let(::decodeTimetable) }
    } catch (_: IOException) {
        null
    }
}
