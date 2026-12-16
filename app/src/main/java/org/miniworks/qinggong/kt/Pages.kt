package org.miniworks.qinggong.kt

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import kotlinx.coroutines.delay

@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    onLogin: (() -> Unit)? = null,
    onScan: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    feed: (@Composable (LazyListState, @Composable () -> Unit) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    val list = rememberLazyListState()
    var titleHeight by remember { mutableIntStateOf(0) }
    val collapsed by remember(feed != null) {
        derivedStateOf {
            if (feed != null) list.firstVisibleItemIndex > 0
            else titleHeight > 0 && scroll.value >= titleHeight
        }
    }
    Column(
        Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 44.dp)) {
            if (onBack != null) {
                Row(
                    Modifier.align(Alignment.CenterStart).padding(start = 10.dp).action("返回", onBack),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, Modifier.size(25.dp), colors.primary)
                    Text("返回", color = colors.primary)
                }
            }
            if (collapsed) {
                Text(title, Modifier.align(Alignment.Center).semantics { heading() }, style = Type.headline)
                HorizontalDivider(Modifier.align(Alignment.BottomCenter), thickness = .5.dp, color = colors.outline)
            }
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
                if (onLogin != null) TextAction("登录", onClick = onLogin)
                if (onScan != null) ScanButton(onScan)
                if (onSettings != null) Box(Modifier.action("打开设置", onSettings), Alignment.Center) {
                    Icon(Icons.Outlined.Settings, null, Modifier.size(25.dp), colors.primary)
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 720.dp).fillMaxWidth()) {
            val viewport = maxHeight
            val heading: @Composable () -> Unit = {
                Text(
                    title, Modifier.onSizeChanged { titleHeight = it.height }
                        .padding(bottom = 6.dp).semantics { heading() },
                    style = Type.largeTitle
                )
            }
            if (feed != null) feed(list, heading)
            else Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)) {
                heading()
                Column(Modifier.fillMaxWidth().heightIn(min = viewport).padding(bottom = 24.dp), content = content)
            }
        }
        bottomBar()
        Spacer(Modifier.fillMaxWidth().background(if (onBack == null || feed != null) colors.surface else colors.background)
            .windowInsetsBottomHeight(WindowInsets.safeDrawing))
    }
}

@Composable
fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surface)) {
        Hairline()
        val compact = maxWidth / Tab.entries.size < with(LocalDensity.current) { 11.sp.toDp() * 4 + 6.dp }
        Row(Modifier.fillMaxWidth().height(49.dp).selectableGroup()) {
            Tab.entries.forEach { item ->
                val active = item == selected
                val source = remember { MutableInteractionSource() }
                Column(
                    Modifier.weight(1f).fillMaxHeight().pressFeedback(source, item.label)
                        .selectable(active, source, null, role = Role.Tab) { onSelect(item) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(item.icon, null, Modifier.size(25.dp), if (active) colors.primary else colors.onSurfaceVariant)
                    val label = if (!compact) item.label else when (item) {
                        Tab.Home -> "首页"
                        Tab.Info -> "综合"
                        Tab.Teaching -> "教学"
                        Tab.Services -> "办事"
                        Tab.Profile -> "我的"
                    }
                    Text(label, color = if (active) colors.primary else colors.secondaryText, style = Type.caption2)
                }
            }
        }
    }
}

@Composable
internal fun Home(
    portal: Portal, news: HomeNews?, table: Timetable?, power: PowerStore, buy: () -> Unit, refreshPower: () -> Unit, onRefresh: () -> Unit,
    open: (String, String) -> Unit, onMore: () -> Unit, onCourses: () -> Unit
) {
    val articles = news?.articles
    PowerCard(power, buy, refreshPower)
    Group("综合要闻", action = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (articles != null) {
                Box(Modifier.action("刷新新闻", onRefresh), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(21.dp), colors.primary)
                }
            }
            TextAction("更多", onClick = onMore)
        }
    }) {
        if (news != null && news.features.isNotEmpty()) FeaturedNews(portal, news.features, open)
        when {
            articles == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.fillMaxWidth().height(136.dp).background(colors.background,
                    androidx.compose.foundation.shape.RoundedCornerShape(9.dp)))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.primary, trackColor = colors.outline)
                Text("正在加载综合要闻…", style = Type.footnote, color = colors.secondaryText)
            }
            articles.isEmpty() -> Retry(onRefresh)
            else -> articles.forEachIndexed { index, article ->
                if (index > 0) Hairline(16)
                GroupRow(Modifier.action(article.title) { open(article.title, article.url) }) {
                    Text(article.title, Modifier.weight(1f))
                    Text(article.date, color = colors.secondaryText, style = Type.footnote, softWrap = false)
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(table) {
        while (table != null) {
            now = LocalDateTime.now()
            delay((60 - now.second) * 1000L)
        }
    }
    val next = remember(table, now) { table?.nextClass(now) }
    Group(if (table?.sample == true) "下一节课 · 示例课表" else "下一节课") {
        GroupRow(Modifier.action("查看课表", onCourses)) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(25.dp), colors.primary)
            Column(Modifier.weight(1f)) {
                if (next == null) Text(if (table == null) "暂无课表" else "今明两天暂无后续课程",
                    color = colors.secondaryText)
                else {
                    Text(next.course.name)
                    Text("${next.label} ${next.start}  ${next.course.room}",
                        style = Type.footnote, color = colors.secondaryText)
                }
            }
            Chevron()
        }
    }
}

@Composable
fun Retry(onRetry: () -> Unit) {
    TextAction("加载失败，重试", Modifier.fillMaxWidth(), onRetry)
}
