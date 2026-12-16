package org.miniworks.qinggong.kt

import android.net.http.SslError
import android.webkit.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun safeHttps(raw: String): Boolean {
    if (!raw.startsWith("https://", true) || raw.any { it.isISOControl() || it.isWhitespace() } ||
        '\\' in raw || '@' in raw.substringAfter("://").substringBefore('/').substringBefore('?')) return false
    val page = raw.toHttpUrlOrNull() ?: return false
    return page.isHttps && page.username.isEmpty() && page.password.isEmpty() &&
        (page.port == 443 || (page.host == "h5cloud.17wanxiao.com" && page.port == 18443))
}

internal fun permittedFrame(raw: String, payment: Boolean, network: Boolean, qr: Boolean): Boolean {
    if (!safeHttps(raw)) return false
    val page = raw.toHttpUrlOrNull() ?: return false
    val school = page.host == "zzuli.edu.cn" || page.host.endsWith(".zzuli.edu.cn")
    return when {
        qr -> trustedNavigation(raw, false)
        payment -> trustedNavigation(raw, true) || walletGateway(raw)
        network -> page.host == "zzzh.net.cn" || school || walletGateway(raw)
        else -> school
    }
}

@Suppress("DEPRECATION")
internal fun WebSettings.restrictLocalAccess() {
    allowFileAccess = false
    allowContentAccess = false
    allowFileAccessFromFileURLs = false
    allowUniversalAccessFromFileURLs = false
    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
}

internal open class CampusClient : WebViewClient() {
    final override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
    }
}
