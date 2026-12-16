package org.miniworks.qinggong.kt

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val palette = listOf(
    Color(0xFF785994), Color(0xFF966036), Color(0xFF47649C), Color(0xFFAA5263),
    Color(0xFF3872AE), Color(0xFF277D79), Color(0xFFB12D43), Color(0xFF427450)
)
private val weekdays = "一二三四五六日"
private fun Course.accent() = palette[colorIndex]
private fun LocalDate.monthDay() = "${monthValue}月${dayOfMonth}日"

@Composable
internal fun CoursesScreen(table: Timetable?, onImport: (Timetable) -> Unit, refresh: () -> Unit,
    sync: () -> Unit, open: (String, String) -> Unit, bottom: @Composable () -> Unit) {
    val dark = colors.background == Color.Black
    val backdrop = if (dark) Color(0xFF1D1E23) else colors.background
    val ink = colors.onSurface
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay((60 - now.second) * 1000L)
        }
    }
    val today = now.toLocalDate()
    val current = table?.currentWeek(today) ?: 1
    val last = table?.maxWeek ?: 1
    var week by remember(table, current) { mutableIntStateOf(current.coerceIn(1, last)) }
    val monday = today.minusDays(today.dayOfWeek.value - 1L).plusWeeks((week - current).toLong())
    val days = remember(table, week) {
        (1..7).map { courseBlocks(table?.courseOn(week, it).orEmpty()) }
    }
    var detail by remember(week, table) { mutableStateOf<Pair<Int, CourseBlock>?>(null) }
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember(table?.syncedAt) { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use {
                        importTimetable(context.filesDir, it) { ensureActive() }
                    }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
            busy = false
            message = when {
                result == null -> "无法导入。请选择不超过 512 KB 的课表 JSON 文件。" +
                    if (table != null) "原课表已保留。" else ""
                result.sample -> "已导入示例课表。"
                else -> "已导入课表，共 ${result.days.sumOf { it.size }} 条课程记录。"
            }
            if (result != null) onImport(result)
        }
    }

    Column(Modifier.fillMaxSize().background(backdrop).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(when {
                    table == null -> "我的课表"
                    week == current -> "第${week}周  周${weekdays[today.dayOfWeek.value - 1]}"
                    else -> "第${week}周"
                }, style = Type.title3, fontWeight = FontWeight.SemiBold)
                if (week != current && current in 1..last) {
                    TextAction("回到本周") { week = current }
                } else Text(if (week == current) today.format(DateTimeFormatter.ofPattern("yyyy/M/d"))
                    else monday.monthDay() + "起", color = colors.secondaryText, style = Type.footnote)
            }
            if (table != null) {
                WeekButton(true, week > 1) { week-- }
                WeekButton(false, week < last) { week++ }
            }
            Box(Modifier.action("同步课表") { if (!busy) { message = null; sync() } }, Alignment.Center) {
                Icon(Icons.Outlined.Refresh, null, Modifier.size(23.dp), ink)
            }
            Box {
                Box(Modifier.action("课表选项") { menu = true }, Alignment.Center) {
                    Icon(Icons.Outlined.MoreVert, null, Modifier.size(24.dp), ink)
                }
                DropdownMenu(menu, { menu = false }, containerColor = colors.surface) {
                    table?.syncedAt?.let {
                        val time = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                        Text("同步于 " + time.format(DateTimeFormatter.ofPattern("MM月dd日 HH:mm")),
                            Modifier.padding(16.dp), style = Type.footnote, color = colors.secondaryText)
                        Hairline()
                    }
                    DropdownMenuItem({ Text("文件导入") }, {
                        menu = false
                        try {
                            picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        } catch (_: ActivityNotFoundException) {
                            message = "设备未提供文件选择器。"
                        }
                    }, enabled = !busy)
                    DropdownMenuItem({ Text("重新读取本地课表") }, {
                        menu = false
                        message = null
                        refresh()
                    }, enabled = !busy)
                }
            }
        }
        val note = if (busy) "正在导入…" else message ?: if (table?.sample == true) "示例课表" else null
        if (note != null) Text(note, Modifier.padding(horizontal = 12.dp).semantics {
            liveRegion = LiveRegionMode.Polite
        }, style = Type.footnote, color = colors.secondaryText)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (table == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("还没有课表", style = Type.headline)
                    TextAction("同步教务课表", onClick = sync)
                }
            } else {
                val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val gutter = 32.dp * scale
                val slot = maxOf((maxWidth - gutter) / 7, 44.dp * scale)
                val row = maxOf(48.dp * scale, (maxHeight - 46.dp * scale) / 8)
                val horizontal = rememberScrollState()
                val vertical = rememberScrollState()
                val density = LocalDensity.current
                LaunchedEffect(week, today, slot) {
                    if (week == current) horizontal.scrollTo(with(density) { slot.roundToPx() } *
                        (today.dayOfWeek.value - 2).coerceAtLeast(0))
                }
                Column {
                    Row(Modifier.height(46.dp * scale)) {
                        Box(Modifier.width(gutter).fillMaxHeight(), Alignment.Center) {
                            Text("${monday.monthValue}\n月", style = Type.caption1, textAlign = TextAlign.Center)
                        }
                        Row(Modifier.horizontalScroll(horizontal)) {
                            repeat(7) { index ->
                                val date = monday.plusDays(index.toLong())
                                val active = date == today
                                Column(Modifier.width(slot), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(weekdays[index].toString(), style = Type.caption1,
                                        color = if (active) ink else colors.secondaryText)
                                    Box(Modifier.size(22.dp * scale).background(
                                        if (active) ink else Color.Transparent, RoundedCornerShape(5.dp)), Alignment.Center) {
                                        Text(date.dayOfMonth.toString(), style = Type.caption1,
                                            color = if (active) backdrop else colors.secondaryText)
                                    }
                                }
                            }
                        }
                    }
                    Column(Modifier.verticalScroll(vertical)) {
                    Row {
                        Column(Modifier.width(gutter), horizontalAlignment = Alignment.CenterHorizontally) {
                            for (period in 1..table.maxPeriod) {
                                Column(Modifier.height(row), horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center) {
                                    Text(period.toString(), style = Type.subhead)
                                    table.time(period)?.split('-')?.forEach {
                                        Text(it.take(5), fontSize = 10.sp, lineHeight = 13.sp,
                                            color = colors.secondaryText, maxLines = 1)
                                    }
                                }
                            }
                        }
                        Row(Modifier.horizontalScroll(horizontal)) {
                            days.forEachIndexed { index, blocks ->
                                Box(Modifier.width(slot).height(row * table.maxPeriod)) {
                                    for (block in blocks) {
                                        val rows = block.periods.last - block.periods.first + 1
                                        val course = block.courses.first()
                                        val label = "周${weekdays[index]} 第${block.periods.first}节 " +
                                            block.courses.joinToString { it.name }
                                        CourseTile(Modifier.offset(y = row * (block.periods.first - 1))
                                            .fillMaxWidth().height(row * rows).padding(1.dp)
                                            .action(label) { detail = index to block }, course, rows, block.courses.size)
                                    }
                                }
                            }
                        }
                    }
                    TeachingEntry(open)
                    }
                }
                if (days.all { it.isEmpty() }) Text("本周暂无课程", Modifier.align(Alignment.Center),
                    color = colors.secondaryText, style = Type.headline)
            }
        }
        if (table == null) TeachingEntry(open)
        bottom()
    }
    detail?.let { (index, block) ->
        CourseDetail(table, week, monday.plusDays(index.toLong()), block) { detail = null }
    }
}

@Composable
private fun TeachingEntry(open: (String, String) -> Unit) {
    Box(Modifier.padding(12.dp)) {
        Group {
            GroupRow(Modifier.action("智慧教学") { open("智慧教学", "https://zhjx.zzuli.edu.cn/zhjx/") }) {
                Icon(Icons.Outlined.DateRange, null, tint = colors.primary)
                Text("智慧教学", Modifier.weight(1f))
                Chevron()
            }
        }
    }
}

@Composable
private fun WeekButton(previous: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = if (previous) "上一周" else "下一周"
    Box(if (enabled) Modifier.action(label, onClick) else Modifier.size(44.dp), Alignment.Center) {
        Icon(if (previous) Icons.AutoMirrored.Rounded.KeyboardArrowLeft else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            null, Modifier.size(25.dp), if (enabled) colors.onSurface else colors.outline)
    }
}

@Composable
private fun CourseTile(modifier: Modifier, course: Course, rows: Int, total: Int) {
    val shape = RoundedCornerShape(9.dp)
    val edge = if (colors.background == Color.Black) Color(0xFFF2C35C) else Color(0xFFDAA33F)
    val type = Type.caption1.copy(fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center)
    Column(modifier.clip(shape).background(course.accent()).border(1.6.dp, edge, shape)
        .padding(horizontal = 3.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        Text(course.name, style = type, fontWeight = FontWeight.Medium, color = Color.White,
            maxLines = if (rows == 1) 2 else 3, overflow = TextOverflow.Ellipsis)
        if (rows > 1 && course.room.isNotBlank()) {
            val room = course.room.substringAfter('[').removeSuffix("]")
            Text("@$room", style = type, color = Color.White, maxLines = if (total > 1) 2 else 3,
                overflow = TextOverflow.Ellipsis)
        }
        if (total > 1) Text("+${total - 1}", color = Color.White, style = Type.caption2)
        else if (rows > 1 && course.teacher.isNotBlank()) Text(course.teacher, style = type,
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CourseDetail(table: Timetable?, week: Int, date: LocalDate, block: CourseBlock, close: () -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val light = colors.surface.luminance() > .5f
        SideEffect {
            val window = (view.parent as DialogWindowProvider).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
        FullScreenPane("课程详情", close) {
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp)) {
                TextAction("关闭", Modifier.align(Alignment.CenterStart), close)
                Text("课程详情", Modifier.align(Alignment.Center), style = Type.headline)
            }
            Hairline()
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp)) {
                block.courses.forEach { course ->
                    val span = course.spanAt(block.periods.first)
                    val periods = if (span.first == span.last) "${span.first}" else "${span.first}–${span.last}"
                    val start = table.sectionTime(span.first)?.substringBefore('-')
                    val end = table.sectionTime(span.last)?.substringAfter('-')
                    val time = if (start != null && end != null) "  $start–$end" else ""
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(5.dp).height(34.dp).clip(RoundedCornerShape(3.dp)).background(course.accent()))
                        Text(course.name, Modifier.padding(start = 12.dp), style = Type.largeTitle)
                    }
                    Spacer(Modifier.height(20.dp))
                    DetailField("教师", course.teacher)
                    Hairline()
                    DetailField("时间", "第 $week 周  ${date.monthDay()} 周${weekdays[date.dayOfWeek.value - 1]}\n第 $periods 节$time")
                    Hairline()
                    DetailField("教室", course.room)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = Type.footnote, color = colors.secondaryText)
        Text(value.ifBlank { "—" }, style = Type.body)
    }
}
