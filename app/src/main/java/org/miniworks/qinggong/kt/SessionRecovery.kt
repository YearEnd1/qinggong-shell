package org.miniworks.qinggong.kt

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

// Rebuild the portal session from a still-valid CAS ticket (CASTGC) without
// opening the visible login sheet or clearing any local data.
@SuppressLint("SetJavaScriptEnabled")
private suspend fun recoverPortalSession(context: Context, portal: Portal): Session =
    withContext(Dispatchers.Main.immediate) {
        val cookies = CookieManager.getInstance()
        if (cookiePair(cookies.getCookie(CAS), "CASTGC") == null) return@withContext Session.SignedOut
        val view = WebView(context)
        try {
            cookies.setAcceptCookie(true)
            cookies.setAcceptThirdPartyCookies(view, true)
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                userAgentString = DESKTOP
            }
            view.webViewClient = WebViewClient()
            val display = context.resources.displayMetrics
            val width = display.widthPixels.coerceAtLeast(1)
            val height = display.heightPixels.coerceAtLeast(1)
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
            view.loadUrl(EXCHANGE)
            val deadline = SystemClock.elapsedRealtime() + 20_000
            do {
                coroutineContext.ensureActive()
                delay(600)
                if (portal.check() == Session.SignedIn) {
                    val refreshed = portal.sessionCookie() != null
                    if (refreshed) {
                        cookies.flush()
                        return@withContext Session.SignedIn
                    }
                }
            } while (SystemClock.elapsedRealtime() < deadline)
            Session.Unknown
        } finally {
            cookies.flush()
            view.stopLoading()
            view.destroy()
        }
    }

internal suspend fun ensurePortalSession(context: Context, portal: Portal): Session {
    var status = portal.check()
    if (status == Session.SignedIn) return status
    if (portal.hasCasTicket()) {
        val recovered = recoverPortalSession(context, portal)
        if (recovered == Session.SignedIn) return recovered
        if (recovered == Session.SignedOut) status = Session.SignedOut
    }
    if (status == Session.Unknown) {
        repeat(2) {
            delay(700L * (it + 1))
            status = portal.check()
            if (status == Session.SignedIn) return status
        }
    }
    return status
}
