package org.miniworks.qinggong.kt

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@Composable
internal fun WorkbenchScreen(portal: Portal, visible: Boolean, close: () -> Unit, login: () -> Unit,
    revision: Int, read: (String, MessageDetail, Boolean) -> Unit, open: (String, String) -> Unit) {
    var selected by remember { mutableStateOf<WorkKind?>(null) }
    val kind = selected
    val back = { if (kind == null) close() else selected = null }
    BackHandler(visible, back)
    val scroll = rememberScrollState()
    var refresh by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    val badges = remember(refresh, revision) { mutableStateMapOf<WorkKind, Int?>() }
    LaunchedEffect(refresh, revision) {
        val slots = Semaphore(4)
        WorkKind.entries.forEach { entry ->
            launch {
                val value = slots.withPermit { portal.workBadge(entry) }
                // A list opened during the initial refresh may already have a newer count.
                if (entry !in badges) badges[entry] = value
            }
        }
    }
    val title = kind?.title ?: "工作台"
    Box(if (visible) Modifier else Modifier.clearAndSetSemantics {}) {
        FullScreenPane(title, back) {
            Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 10.dp)) {
                if (kind == null) TextAction("关闭", Modifier.align(Alignment.CenterStart), back)
                else BackButton(Modifier.align(Alignment.CenterStart), back)
                Text(title, Modifier.align(Alignment.Center), style = Type.headline)
                Box(Modifier.align(Alignment.CenterEnd).action(if (kind == null) "刷新工作台" else "刷新列表") {
                    if (kind == null) refresh++ else reload++
                }, Alignment.Center) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(25.dp), colors.primary)
                }
            }
            Hairline()
            val body = Modifier.fillMaxSize().background(colors.background)
            if (kind == null) {
                Column(body.verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Group {
                        WorkKind.entries.forEachIndexed { index, entry ->
                            if (index != 0) Hairline(16)
                            WorkMenuRow(entry, badges[entry]) {
                                if (entry == WorkKind.Mail) open(entry.title, SCHOOL_MAIL) else selected = entry
                            }
                        }
                    }
                    if (badges.size < WorkKind.entries.size) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else if (badges.values.any { it == null }) {
                        Text("— 表示未能获取数量，可刷新重试。", style = Type.footnote, color = colors.secondaryText)
                        if (badges.values.all { it == null }) TextAction("重新登录", onClick = login)
                    }
                }
            } else key(kind, reload, revision) {
                WorkList(body, portal, kind, login, { badges[kind] = it }) { row ->
                    if (row.message != null) read(row.title, row.message.copy(url = row.url ?: row.message.url), true)
                    else row.url?.let { open(kind.title, it) }
                }
            }
        }
    }
}

@Composable
private fun WorkMenuRow(kind: WorkKind, count: Int?, open: () -> Unit) {
    val tap = if (kind.countOnly) Modifier else Modifier.action(kind.title, open)
    Row(tap.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(kind.title, style = Type.body, color = if (kind.countOnly) colors.secondaryText else colors.onSurface)
            if (kind.countOnly) Text("门户未提供独立入口", style = Type.footnote, color = colors.secondaryText)
        }
        Box(Modifier.widthIn(min = 26.dp), contentAlignment = Alignment.Center) {
            if (count != null && count > 0) {
                Text(count.toString(), Modifier.background(colors.primary, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp), color = colors.onPrimary, style = Type.subhead)
            } else Text(count?.toString() ?: "—", color = colors.secondaryText, style = Type.subhead)
        }
        if (kind.countOnly) Spacer(Modifier.width(25.dp)) else Chevron()
    }
}

private enum class ListStatus { Loading, Ready, Failed }

@Composable
private fun WorkList(modifier: Modifier, portal: Portal, kind: WorkKind, login: () -> Unit,
    onCount: (Int) -> Unit, open: (WorkRow) -> Unit) {
    val rows = remember { mutableStateListOf<WorkRow>() }
    var total by remember { mutableIntStateOf(0) }
    var next by remember { mutableIntStateOf(1) }
    var status by remember { mutableStateOf(ListStatus.Loading) }
    LaunchedEffect(status) {
        if (status != ListStatus.Loading) return@LaunchedEffect
        val page = portal.workPage(kind, next)
        if (page == null) {
            status = ListStatus.Failed
        } else {
            rows.addAll(page.rows)
            total = page.count
            onCount(total)
            next++
            status = ListStatus.Ready
        }
    }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(rows) { row ->
            Group {
                val available = row.url != null || row.message != null
                val tap = if (!available) Modifier else Modifier.action(row.title) { open(row) }
                GroupRow(tap) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.title, style = Type.body)
                        if (row.subtitle.isNotEmpty()) Text(row.subtitle, style = Type.footnote, color = colors.secondaryText)
                        if (!available) Text("该条目门户未提供移动端页面", style = Type.footnote, color = colors.secondaryText)
                    }
                    if (available) Chevron()
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    status == ListStatus.Loading -> Text("加载中…", color = colors.secondaryText)
                    status == ListStatus.Failed -> {
                        TextAction("加载失败，点此重试") { status = ListStatus.Loading }
                        if (rows.isEmpty()) TextAction("重新登录", onClick = login)
                    }
                    rows.isEmpty() -> Text("暂无记录", color = colors.secondaryText)
                    rows.size < total -> TextAction("加载更多") { status = ListStatus.Loading }
                }
            }
        }
    }
}
