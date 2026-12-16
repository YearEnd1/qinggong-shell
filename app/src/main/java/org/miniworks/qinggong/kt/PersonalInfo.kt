package org.miniworks.qinggong.kt

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView

internal fun hiddenField(value: String): String = when {
    '@' in value -> value.take(1) + "****@" + value.substringAfterLast('@')
    value.length <= 4 -> "****"
    else -> value.take(2) + "****" + value.takeLast(2)
}

@Composable
internal fun PersonalInfo(summary: Profile, portal: Portal, back: () -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember(retry) { mutableStateOf(true) }
    val details by produceState<Profile?>(null, retry) {
        value = MessageRepository(portal).account(detailed = true)
        loading = false
    }
    val profile = details ?: summary
    var reveal by remember { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) reveal = false
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
    BackHandler(onBack = back)
    Page("个人信息", onBack = back) {
        if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (details == null) TextAction("完整信息加载失败，点此重试") { retry++ }
        Group("校园账号", action = {
            val tint = colors.primary
            Box(Modifier.action(if (reveal) "隐藏个人信息" else "显示个人信息") { reveal = !reveal },
                Alignment.Center) {
                Canvas(Modifier.size(24.dp, 15.dp)) {
                    val stroke = Stroke(2.dp.toPx())
                    drawOval(tint, style = stroke)
                    drawCircle(tint, size.height * .23f, style = stroke)
                    if (!reveal) drawLine(tint, Offset.Zero, Offset(size.width, size.height), stroke.width)
                }
            }
        }) {
            profile.fields.forEachIndexed { index, (label, value) ->
                if (index > 0) Hairline(16)
                GroupRow {
                    Text(label, Modifier.weight(.4f))
                    Text(if (reveal || label == "身份") value else hiddenField(value),
                        Modifier.weight(.6f), color = colors.secondaryText, style = Type.subhead,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
    }
}
