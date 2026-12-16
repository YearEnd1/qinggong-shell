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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

internal fun serviceIcon(name: String) = with(Icons.Outlined) {
    when {
        name == "网格服务" -> Share
        name == "通讯指南" -> Call
        name == "学院QQ群" -> Person
        name == "周会表" -> Icons.AutoMirrored.Outlined.List
        name == "校园卡" || name == "上网账号" -> AccountBox
        name == "宿舍购电" || name == "学生公寓管理系统" -> Home
        name == "轻大迎新" -> Star
        name == "校园百事通" || name.contains("搜索") || name.contains("检索") -> Search
        name.contains("校历") || name.contains("预约") || name.contains("教务") -> DateRange
        name.contains("申请") || name.contains("请假") || name.contains("报名") -> Edit
        name.contains("地图") || name.contains("场馆") -> Place
        name.contains("意见") || name.contains("信箱") -> Email
        name.contains("报到") || name.contains("签到") || name.contains("测评") -> CheckCircle
        name.contains("图书") || name.contains("课程") || name.contains("课堂") -> Icons.AutoMirrored.Outlined.List
        name.contains("学生") || name.contains("辅导") -> Person
        else -> Info
    }
}
private fun categoryIcon(name: String) = with(Icons.Outlined) {
    when (name.substringBefore('/')) {
        "来访" -> Place
        "在线学习" -> Search
        "学生事务" -> Person
        "职工事务" -> Build
        "校园文化" -> Home
        "联系方式" -> Call
        else -> Info
    }
}

@Composable
internal fun ServicesScreen(portal: Portal, signedIn: Boolean, library: ServiceLibrary, launch: (Service) -> Unit) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    var categories by remember { mutableStateOf(combinedCatalog(publicCategories)) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(attempt) { mutableStateOf(false) }
    LaunchedEffect(attempt, signedIn) {
        val result = if (signedIn) ServiceCatalog(portal, true).load() ?: ServiceCatalog(portal).load()
            else ServiceCatalog(portal).load()
        if (result == null) failed = true else categories = combinedCatalog(result)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
        .background(colors.surface).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Search, null, Modifier.size(25.dp), colors.secondaryText)
        BasicTextField(query, { query = it; expanded = null },
            Modifier.weight(1f).padding(horizontal = 8.dp).heightIn(min = 44.dp)
                .semantics { contentDescription = "搜索服务" },
            singleLine = true, textStyle = Type.body.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary)
        ) { input ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("搜索服务", color = colors.secondaryText)
                input()
            }
        }
        if (query.isNotEmpty()) Box(Modifier.action("清除搜索") { query = ""; expanded = null }, Alignment.Center) {
            Icon(Icons.Outlined.Clear, null, Modifier.size(20.dp), colors.secondaryText)
        }
    }
    fun access(service: Service) = signedIn || !service.needLogin
    val all = remember(categories) { (hotServices + categories.flatMap { it.services }).associateBy { it.name } }
    var more by remember { mutableStateOf(false) }
    val hot = hotServices.map { all[it.name] ?: it }.filter { it.name.matchesQuery(query) }.let {
        if (!more && query.isBlank()) it.take(4) else it
    }
    if (hot.isNotEmpty()) Group("热门服务", action = {
        if (query.isBlank()) TextAction(if (more) "收起" else "更多") { more = !more }
    }) {
        ServiceGrid(hot, ::access, launch)
    }
    if (query.isBlank()) {
        ServiceList("我的收藏", library.favorites, all, ::access, launch)
        ServiceList("最近访问", library.recent.take(4), all, ::access, launch)
    }
    val filtered = categories.mapIndexedNotNull { index, category ->
        val matches = if (category.name.matchesQuery(query)) category.services
            else category.services.filter { it.name.matchesQuery(query) }
        if (matches.isEmpty()) null else index to matches
    }
    if (filtered.isNotEmpty()) Group("全部服务") {
        filtered.forEachIndexed { pos, (index, matches) ->
            val name = categories[index].name
            val show = expanded == name || (query.isNotBlank() && expanded == null)
            if (pos > 0) Hairline(16)
            GroupRow(Modifier.action(name) { expanded = if (show) "" else name }) {
                Icon(categoryIcon(name), null, Modifier.size(25.dp), colors.primary)
                Text(name, Modifier.weight(1f))
                if (show) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(25.dp), colors.onSurfaceVariant)
                else Chevron()
            }
            if (show) matches.forEach { service ->
                Hairline(53)
                val enabled = access(service)
                val click = if (enabled) Modifier.action(service.name) { launch(service) } else Modifier
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (service.name == "上网缴费") WifiIcon(colors.primary)
                    else Icon(serviceIcon(service.name), null, Modifier.size(23.dp), colors.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).then(click).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                        Text(service.name, color = if (enabled) colors.onSurface else colors.secondaryText)
                        if (!enabled) Text("登录后可用", style = Type.caption1, color = colors.secondaryText)
                        else if (service.url.isBlank() && service.name != "校园卡")
                            Text("在 i 轻工大中查看", style = Type.caption1, color = colors.secondaryText)
                    }
                    FavoriteButton(library, service.name)
                }
            }
        }
    } else if (hot.isEmpty()) {
        Spacer(Modifier.height(16.dp))
        Group { GroupRow { Text("没有匹配的服务", color = colors.secondaryText) } }
    }
    if (failed) TextAction("完整目录加载失败，点此重试", Modifier.fillMaxWidth()) { attempt++ }
}
