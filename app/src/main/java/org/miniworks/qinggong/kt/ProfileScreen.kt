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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Settings
import kotlinx.coroutines.launch

@Composable
internal fun ProfileScreen(
    portal: Portal, session: Session?, onLogin: () -> Unit, onSettings: () -> Unit,
    revision: Int, readMessage: (String, MessageDetail, Boolean) -> Unit, details: (Profile) -> Unit,
    onWorkbench: () -> Unit
) {
    val signedIn = session == Session.SignedIn
    val repository = remember(portal) { MessageRepository(portal) }
    var account by remember(session) { mutableStateOf<Profile?>(null) }
    var todo by remember(session) { mutableStateOf<Int?>(null) }
    var pending by remember(session) { mutableStateOf<Int?>(null) }
    var unread by remember(session) { mutableStateOf<Inbox?>(null) }
    var read by remember(session) { mutableStateOf<Inbox?>(null) }
    var showRead by remember(session) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var fetching by remember(session, retry) { mutableStateOf(true) }
    var loading by remember(session, showRead, retry, revision) { mutableStateOf(true) }
    LaunchedEffect(session, retry) {
        if (!signedIn) return@LaunchedEffect
        launch { account = repository.account(); fetching = false }
        launch { todo = portal.workBadge(WorkKind.Todo) }
        launch { pending = portal.workBadge(WorkKind.ToRead) }
    }
    LaunchedEffect(session, showRead, retry, revision) {
        if (!signedIn) return@LaunchedEffect
        if (showRead) {
            launch { unread = repository.messages(false) }
            read = repository.messages(true)
        } else unread = repository.messages(false)
        loading = false
    }
    Spacer(Modifier.height(12.dp))
    Group {
        GroupRow {
            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(25.dp), colors.primary)
            Column(Modifier.weight(1f)) {
                Text(when (session) {
                    Session.SignedIn -> "已登录"
                    Session.SignedOut -> "未登录"
                    Session.Unknown -> "登录状态未知"
                    null -> "正在检查登录状态"
                }, style = Type.title3)
                if (signedIn) Text(account?.account ?: "—", color = colors.secondaryText, style = Type.subhead)
            }
            if (!signedIn && session != null) TextAction("登录", onClick = onLogin)
            if (signedIn) when {
                fetching -> Text("加载中…", style = Type.footnote, color = colors.secondaryText)
                account == null -> TextAction("重试") { retry++ }
                else -> TextAction("个人信息") { account?.let(details) }
            }
        }
    }
    if (signedIn) Group("工作台") {
        GroupRow(Modifier.action("打开工作台", onWorkbench)) {
            Text("系统消息 ${unread?.count ?: "—"} · 待办 ${todo ?: "—"} · 待阅 ${pending ?: "—"}",
                Modifier.weight(1f), style = Type.subhead)
            Chevron()
        }
    }
    Group("消息") {
        if (!signedIn) {
            GroupRow { Text("登录后可查看消息", color = colors.secondaryText) }
        } else {
            Segments(listOf(false, true), showRead, { if (it) "已读" else "未读" }) { showRead = it }
            val inbox = if (showRead) read else unread
            when {
                loading -> GroupRow { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                inbox == null -> Retry { retry++ }
                inbox.rows.isEmpty() -> GroupRow {
                    Text(if (showRead) "暂无已读消息" else "暂无未读消息", color = colors.secondaryText)
                }
                else -> inbox.rows.forEach { message ->
                    Hairline(16)
                    GroupRow(Modifier.action(message.title) { readMessage(message.title, message.detail, !showRead) }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(message.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${message.sender} · ${message.time}", color = colors.secondaryText, style = Type.footnote)
                        }
                        Chevron()
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    Group {
        GroupRow(Modifier.action("设置", onSettings)) {
            Icon(Icons.Outlined.Settings, null, Modifier.size(25.dp), colors.primary)
            Text("设置", Modifier.weight(1f))
            Chevron()
        }
    }
}

@Composable
fun Chevron() {
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(25.dp), colors.onSurfaceVariant)
}
