package org.miniworks.qinggong.kt

import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.IOException
import kotlin.coroutines.resume

internal enum class QrResult(val title: String, val detail: String) {
    Authorized("已授权", "请在电脑上查看登录结果"),
    Cancelled("已取消授权", "如需登录，请重新扫码"),
    Expired("二维码已过期", "请刷新电脑上的二维码后重新扫描"),
    Rejected("授权失败", "请检查校园账号登录状态后重新扫码"),
    Unknown("未能确认授权结果", "请先查看电脑是否已登录")
}

internal fun qrResult(value: String?): QrResult? = when (value) {
    "\"authorized\"" -> QrResult.Authorized
    "\"cancelled\"" -> QrResult.Cancelled
    "\"expired\"" -> QrResult.Expired
    "\"rejected\"" -> QrResult.Rejected
    "\"unknown\"" -> QrResult.Unknown
    else -> null
}

private suspend fun WebView.checkQrPage(page: String, script: String): String? =
    suspendCancellableCoroutine { continuation ->
        evaluateJavascript(script) { reply ->
            if (continuation.isActive) continuation.resume(reply.takeIf { url == page })
        }
    }

// The school confirmation handler may only call history.back() after a successful
// asynchronous reply. A new WebView has no earlier page and receives no navigation.
internal suspend fun awaitQrResult(view: WebView, page: String): QrResult {
    if (!isSchoolLogin(page)) return QrResult.Unknown
    val script = try {
        withContext(Dispatchers.IO) {
            view.context.assets.open("qr-result.js").bufferedReader().use { it.readText() }
        }
    } catch (_: IOException) {
        return QrResult.Unknown
    }
    val read = """location.origin === 'https://kys.zzuli.edu.cn' && location.pathname === '/cas/openAuth'
        && window.__qinggongQrStatus?.()"""
    return withTimeoutOrNull(120_000L) {
        var attached = false
        var result: QrResult? = null
        while (result == null) {
            if (view.url == page) {
                val value = view.checkQrPage(page, if (attached) read else script)
                result = qrResult(value)
                attached = value == "\"pending\""
            } else {
                attached = false
            }
            if (result == null) delay(if (attached) 300L else 150L)
        }
        result
    } ?: QrResult.Unknown
}

@Composable
internal fun QrResultPane(result: QrResult, visible: Boolean, close: () -> Unit) {
    val success = result == QrResult.Authorized
    val dismiss by rememberUpdatedState(close)
    LaunchedEffect(visible, result) {
        if (visible && success) {
            delay(3000)
            dismiss()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)
        .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(if (success) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null,
            Modifier.size(64.dp), tint = if (success) Color(0xFF28A764) else colors.primary)
        Spacer(Modifier.height(16.dp))
        Text(result.title, style = Type.title2, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(result.detail, style = Type.subhead, color = colors.secondaryText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        TextAction(if (success) "完成" else "返回", onClick = close)
    }
}
