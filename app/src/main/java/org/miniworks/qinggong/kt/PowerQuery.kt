package org.miniworks.qinggong.kt

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal val powerPages = setOf("/CloudPayment/bill/type.do", "/CloudPayment/bill/selectPayProject.do")

internal fun queryPage(url: String, allowEntryRedirect: Boolean = false): Boolean {
    if (!safeHttps(url) || !trustedNavigation(url, true)) return false
    val page = url.toHttpUrlOrNull() ?: return false
    return when (page.host) {
        "hub.17wanxiao.com", "open.17wanxiao.com" -> allowEntryRedirect
        "h5cloud.17wanxiao.com" -> page.encodedPath in powerPages ||
            (allowEntryRedirect && page.encodedPath == "/CloudPayment/user/pay.do")
        else -> false
    }
}

// A one-shot, read-only query. No checkout navigation, camera, external intents or persistent WebView.
@SuppressLint("SetJavaScriptEnabled")
internal suspend fun refreshPower(context: Context, portal: Portal, store: PowerStore): PowerResult {
    if (!store.ready()) return PowerResult.NoEntry
    val entry = store.entry(false)
        ?: return PowerResult.NoEntry
    if (!store.ready() || paymentLink(entry, false) == null) return PowerResult.NoEntry
    val initial = store.reading
    val view = WebView(context)
    return try {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            restrictLocalAccess()
            blockNetworkImage = true
            cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.webViewClient = object : CampusClient() {
            // The personal link enters the catalog through the cloud user landing page.
            private var entering = true
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!store.ready()) return true
                if (!request.isForMainFrame) return request.url.scheme != "https"
                val raw = request.url.toString()
                val upgraded = mainFrameUrl(raw)
                if (request.method != "GET" || !queryPage(upgraded, entering)) return true
                if (upgraded == raw) return false
                view.loadUrl(upgraded)
                return true
            }
            override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
                if (!store.ready() || !queryPage(url, entering)) view.stopLoading()
                if (url.toHttpUrlOrNull()?.encodedPath?.startsWith("/CloudPayment/bill/") == true) entering = false
            }
        }
        val display = context.resources.displayMetrics
        val width = display.widthPixels.coerceAtLeast(1)
        val height = display.heightPixels.coerceAtLeast(1)
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        view.loadUrl(mainFrameUrl(entry))
        var received: PowerReading? = null
        val result = observePower(view, { received = it; store.ready() }, initial?.takeUnless { it.manual }?.room)
        val data = received ?: return result
        if (store.reading !== initial || (initial != null && initial.room.isNotBlank() && data.room != initial.room))
            return PowerResult.ChooseRoom
        if (!store.ready() || portal.identity()?.let(::ownerId) != store.access?.owner || !store.ready())
            return PowerResult.Unavailable
        if (store.save(data)) PowerResult.Updated else PowerResult.Unavailable
    } finally {
        view.webViewClient = WebViewClient()
        view.stopLoading()
        view.destroy()
    }
}
