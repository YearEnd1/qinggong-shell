package org.miniworks.qinggong.kt

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import kotlinx.coroutines.flow.first

@Composable
fun NewsScreen(
    portal: Portal, state: LazyListState, title: @Composable () -> Unit,
    open: (String, String) -> Unit
) {
    val repository = remember(portal) { NewsRepository(portal) }
    val rows = remember { mutableStateListOf<Headline>() }
    var page by remember { mutableIntStateOf(1) }
    var failed by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    LaunchedEffect(page, failed, end) {
        if (end || failed) return@LaunchedEffect
        if (page > 1) {
            // Wait for the newly appended footer, ignoring the previous layout.
            snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
                .first { it == rows.size + 1 }
        }
        val result = repository.load(page)
        if (result == null) failed = true else {
            rows.addAll(result.articles)
            end = !result.hasNext
            page++
        }
    }
    LazyColumn(state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item {
            title()
            InfoSections(portal, open)
            Text("综合要闻", Modifier.padding(vertical = 12.dp), style = Type.headline)
        }
        itemsIndexed(rows) { index, article ->
            val top = if (index == 0) 10.dp else 0.dp
            val bottom = if (index == rows.lastIndex) 10.dp else 0.dp
            Column(Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)).background(colors.surface)) {
                if (index > 0) Hairline(16)
                GroupRow(Modifier.action(article.title) { open(article.title, article.url) }) {
                    Text(article.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(article.date, color = colors.secondaryText, style = Type.footnote, softWrap = false)
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
                if (failed) TextAction("加载失败，点此重试") { failed = false }
                else Text(when {
                    !end -> "正在加载…"
                    rows.isEmpty() -> "暂无内容"
                    else -> "没有更多了"
                }, color = colors.secondaryText, style = Type.subhead)
            }
        }
    }
}

@Composable
private fun InfoSections(portal: Portal, open: (String, String) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    val groups by produceState<Map<String, List<Headline>>?>(null, attempt) {
        value = null
        value = portal.infoSections().orEmpty()
    }
    Group { ServiceGrid(infoServices, { true }, { open(it.name, it.url) }, 5) }
    listOf(infoChannels.take(3), infoChannels.drop(3)).forEach { choices ->
        var selected by remember { mutableStateOf(choices.first()) }
        Spacer(Modifier.height(12.dp))
        Group {
            Segments(choices, selected, { it.name }) { selected = it }
            val items = groups?.get(selected.name)
            if (groups == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (items.isNullOrEmpty()) TextAction("加载失败，点此重试", Modifier.fillMaxWidth()) { attempt++ }
            else items.forEach { article ->
                Hairline(16)
                Column(Modifier.fillMaxWidth().action(article.title) { open(article.title, article.url) }
                    .padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(article.title, style = Type.callout, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(article.date, style = Type.footnote, color = colors.secondaryText)
                }
            }
            Hairline(16)
            TextAction("查看更多", Modifier.fillMaxWidth()) { open(selected.name, selected.url) }
        }
    }
}
