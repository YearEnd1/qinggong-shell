package org.miniworks.qinggong.kt

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class WebTarget(val title: String, val url: String, val login: Boolean = false,
    val electricity: Boolean = false, val service: Boolean = false, val workbench: Boolean = false)

internal fun mainFrameUrl(url: String): String =
    if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

@Composable
internal fun WebSheet(target: WebTarget?, library: ServiceLibrary, onClose: () -> Unit, onPower: suspend (PowerReading) -> Boolean,
    onSynced: (Timetable) -> Unit, onLanded: () -> Unit) {
    // Retain the outgoing content until the slide-out animation ends.
    var previous by remember { mutableStateOf<WebTarget?>(null) }
    if (target != null) SideEffect { previous = target }
    val visible = target != null
    val active by rememberUpdatedState(visible)
    BackHandler(visible, onClose)
    AnimatedVisibility(
        visible,
        enter = slideInHorizontally(motion()) { it },
        exit = slideOutHorizontally(motion()) { it }
    ) {
        val page = target ?: previous ?: return@AnimatedVisibility
        // Keep the URL only for the duration of the exit animation.
        DisposableEffect(page) {
            onDispose { if (previous === page) previous = null }
        }
        val view = LocalView.current
        val light = colors.surface.luminance() > .5f
        DisposableEffect(view, light) {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            val original = controller.isAppearanceLightStatusBars
            controller.isAppearanceLightStatusBars = light
            onDispose { controller.isAppearanceLightStatusBars = original }
        }
        FullScreenPane(page.title, onClose) {
            key(page) {
                WebContent(page, library, visible, onClose, onPower, { if (active) onSynced(it) }) { if (active) onLanded() }
            }
        }
    }
}

@Composable
internal fun FullScreenPane(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colors.surface)
            // Consume taps in empty areas so they cannot activate the page underneath.
            .pointerInput(Unit) { detectTapGestures {} }
            .semantics {
                paneTitle = title
                dismiss {
                    onClose()
                    true
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .navigationBarsPadding().imePadding(),
        content = content
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ColumnScope.WebContent(target: WebTarget, library: ServiceLibrary, visible: Boolean, onClose: () -> Unit,
    onPower: suspend (PowerReading) -> Boolean, onSynced: (Timetable) -> Unit, onLanded: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(attempt) { mutableStateOf(false) }
    var loading by remember(attempt) { mutableStateOf(true) }
    val qr = isSchoolLogin(target.url)
    val card = target.service && target.title == "校园卡"
    val network = target.service && target.title == "上网缴费"
    val grid = target.url.startsWith("https://grid.zzuli.edu.cn/")
    val account = target.title in setOf("修改密码", "修改手机号")
    val workbench = target.workbench
    val payment = target.electricity || card
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val closeOnBack = remember { hostContext.getSharedPreferences("settings", 0).getBoolean("closeOnBack", true) }
    var web by remember(attempt) { mutableStateOf<WebView?>(null) }
    var loginTabs by remember(attempt) { mutableStateOf(false) }
    var wallet by remember(attempt) { mutableStateOf<WalletLink?>(null) }
    val dark = colors.surface.luminance() < .5f
    var lightOverride by remember { mutableStateOf(false) }
    val canTheme = !qr
    val webDark = dark && canTheme && !lightOverride
    val currentDark by rememberUpdatedState(webDark)
    fun applyAppearance(view: WebView, url: String?) {
        val useDark = currentDark && !walletGateway(url.orEmpty())
        if (android.os.Build.VERSION.SDK_INT >= 33)
            view.settings.isAlgorithmicDarkeningAllowed = useDark
        view.setBackgroundColor(if (useDark) 0xff1c1c1e.toInt() else android.graphics.Color.WHITE)
        if (canTheme && url?.startsWith("https://") == true && !walletGateway(url))
            view.evaluateJavascript(webAppearance(useDark), null)
    }
    fun previousPage() {
        val view = web
        if (!target.login && !payment && !network && !qr && target != timetableTarget && view?.canGoBack() == true)
            view.goBack()
        else onClose()
    }
    BackHandler(visible) { if (closeOnBack) onClose() else previousPage() }
    wallet?.let { handoff ->
        AlertDialog(onDismissRequest = { wallet = null }, title = { Text("打开" + handoff.name) },
            text = { Text("请在" + handoff.name + "中核对收款方和金额，再决定是否支付。") },
            confirmButton = { TextAction("继续") {
                wallet = null
                try {
                    hostContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        Uri.parse(handoff.url)).setPackage(handoff.pkg).addCategory(android.content.Intent.CATEGORY_BROWSABLE))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(hostContext, "请先安装或更新" + handoff.name, android.widget.Toast.LENGTH_LONG).show()
                } catch (_: SecurityException) {
                    android.widget.Toast.makeText(hostContext, "系统未允许打开支付应用", android.widget.Toast.LENGTH_LONG).show()
                }
            } }, dismissButton = { TextAction("取消") { wallet = null } })
    }
    var failureReason by remember(attempt) { mutableStateOf("") }
    fun pageError(reason: String) {
        if ((payment || workbench) && failureReason.isEmpty()) {
            failureReason = reason
        }
        failed = true
    }
    fun blockedWorkPage(url: String): Boolean {
        if (!workbench) return false
        val page = Uri.parse(url)
        if (page.host == "portal.zzuli.edu.cn" && page.path == "/huanxing.html") {
            pageError("此页面需要在 i 轻工大内打开。")
        } else if (workUrl(url) == null) {
            pageError("此页面需要调用其他应用。")
        } else return false
        return true
    }
    val restricted = payment || qr
    fun permits(url: String) = permittedFrame(url, payment, network, qr)
    var externalPage by remember(attempt) { mutableStateOf<String?>(null) }
    externalPage?.let { url ->
        AlertDialog(onDismissRequest = { externalPage = null }, title = { Text("在浏览器打开？") },
            text = { Text("将前往 " + Uri.parse(url).host) },
            confirmButton = { TextAction("继续") {
                externalPage = null
                try { hostContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) }
                catch (_: android.content.ActivityNotFoundException) { pageError("没有可用的浏览器") }
                catch (_: SecurityException) { pageError("系统未允许打开此页面") }
            } }, dismissButton = { TextAction("取消") { externalPage = null } })
    }
    val allowReload = !restricted && !network
    var qrState by remember { mutableStateOf<QrResult?>(null) }
    var powerResult by remember { mutableStateOf(PowerResult.Waiting) }
    var powerRetry by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 10.dp)) {
        TextAction("返回", Modifier.align(Alignment.CenterStart), ::previousPage)
        Text(if (qrState == null) target.title else "扫码登录", Modifier.align(Alignment.Center)
            .padding(horizontal = when {
                dark && grid -> 108.dp
                dark && target.service && allowReload -> 100.dp
                target.service || dark -> 78.dp
                else -> 56.dp
            }),
            style = Type.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.align(Alignment.CenterEnd)) {
            if (dark && canTheme)
                TextAction(if (lightOverride) "深色" else "浅色") { lightOverride = !lightOverride }
            if (grid && safeHttps(target.url)) TextAction("浏览器") {
                runCatching { hostContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(target.url))) }
            }
            if (target.service) FavoriteButton(library, target.title)
            if (allowReload) Box(Modifier.action("重载") { attempt++ }, Alignment.Center) {
                Icon(Icons.Outlined.Refresh, null, Modifier.size(25.dp), colors.primary)
            }
        }
    }
    Hairline()
    if (target.login && !failed && loginTabs) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("登录前请阅读并勾选页面底部的隐私声明", Modifier.weight(1f),
                color = colors.secondaryText, style = Type.footnote)
            listOf("账号登录", "手机号登录").forEach { label ->
                TextAction(label, Modifier.padding(start = 8.dp)) {
                    web?.evaluateJavascript(loginTabScript(label), null)
                }
            }
        }
    }
    if (target.electricity && !failed) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(powerResult.note, Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 4.dp),
                color = colors.secondaryText, style = Type.footnote)
            if (powerResult != PowerResult.Waiting) TextAction("重新读取") {
                powerResult = PowerResult.Waiting
                powerRetry++
            }
        }
    }
    if (target == timetableTarget && !failed) {
        Text("正在读取个人课表。如需登录，请在教务页面完成认证。",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = Type.footnote,
            color = colors.secondaryText)
    }
    Box(Modifier.fillMaxWidth().weight(1f)) {
        val result = qrState
        if (result != null || (qr && failed)) {
            QrResultPane(result ?: QrResult.Unknown, visible, onClose)
        } else if (failed) {
            Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(when {
                    payment -> "${target.title}暂时无法打开。$failureReason"
                    target == timetableTarget -> "课表同步失败，未替换本地课表。"
                    target.login -> "无法确认登录状态，请重试。"
                    workbench -> failureReason.ifEmpty { "网页加载失败" }
                    else -> "网页加载失败"
                }, color = colors.secondaryText)
                if (payment) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val official = remember(context) { context.packageManager.getLaunchIntentForPackage("io.cordova.zhqy") }
                    Text("可在「个人中心 → 设置 → 通用设置 → 缴费」更新${target.title}入口。",
                        Modifier.padding(vertical = 12.dp), style = Type.footnote, color = colors.secondaryText)
                    if (official != null) TextAction("打开 i 轻工大") {
                        try {
                            context.startActivity(official)
                            onClose()
                        } catch (_: android.content.ActivityNotFoundException) {
                            failureReason = "未找到 i 轻工大。"
                        }
                    }
                }
                if (workbench && safeHttps(target.url)) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    TextAction("在浏览器打开") {
                        try {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(target.url)))
                        } catch (_: android.content.ActivityNotFoundException) {
                            failureReason = "未找到可用浏览器。"
                        }
                    }
                }
                if (!allowReload) TextAction("返回", onClick = onClose) else TextAction("重试") { attempt++ }
            }
        } else key(attempt) {
            val pageScope = rememberCoroutineScope()
            val cookies = remember { CookieManager.getInstance() }
            val initial = remember { if (target.login) cookiePair(cookies.getCookie(CAS), "CASTGC") else null }
            var confirmed by remember { mutableStateOf(false) }
            var exchanging by remember { mutableStateOf(false) }
            var landed by remember { mutableStateOf(false) }
            fun finishLogin() {
                if (landed || failed || web == null) return
                landed = true
                cookies.flush()
                if (BuildConfig.DEBUG) Log.i(TAG, "login landed")
                onLanded()
            }
            // The CAS form can set CASTGC without navigating the main frame.
            LaunchedEffect(visible, powerRetry) {
                if (!visible || (!qr && !target.login && target != timetableTarget && !target.electricity)) return@LaunchedEffect
                // AndroidView creates its instance during composition. Observe the published
                // instance from the effect even if the page never calls onPageFinished.
                val view = snapshotFlow { web }.filterNotNull().first()
                if (qr) {
                    qrState = awaitQrResult(view, target.url)
                    return@LaunchedEffect
                }
                if (target.electricity) {
                    powerResult = observePower(view, onPower)
                    if (powerResult == PowerResult.Unavailable) pageError("云缴费未返回宿舍项目，请重新关联个人入口。")
                    return@LaunchedEffect
                }
                if (target == timetableTarget) {
                    syncSchedule(view, { failed = true }, onSynced)
                    return@LaunchedEffect
                }
                while (!confirmed && !exchanging) {
                    val current = cookiePair(cookies.getCookie(CAS), "CASTGC")
                    if (current != null && current != initial) break
                    delay(500)
                }
                if (!exchanging) {
                    exchanging = true
                    view.settings.userAgentString = DESKTOP
                    view.loadUrl(EXCHANGE)
                }
                // A portal redirect or a stored cookie alone cannot establish a live session.
                val portal = Portal(cookies)
                val verified = withTimeoutOrNull(25_000) {
                    var interval = 500L
                    do {
                        delay(interval)
                        interval = (interval * 2).coerceAtMost(3000)
                    } while (portal.check() != Session.SignedIn)
                    true
                }
                if (verified == true) finishLogin() else failed = true
            }
            AndroidView(
                // Some WebView providers draw the initial blank frame outside their bounds.
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { context ->
                    val themed = if (dark && canTheme)
                        android.view.ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar)
                    else android.view.ContextThemeWrapper(context, android.R.style.Theme_Material_Light_NoActionBar)
                    WebView(themed).apply {
                        web = this
                        settings.javaScriptEnabled = true
                        applyAppearance(this, null)
                        if (grid) {
                            setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                        }
                        if (target.login || grid) settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                        settings.domStorageEnabled = true
                        if (network || payment) settings.javaScriptCanOpenWindowsAutomatically = true
                        if (target.url.startsWith(INFO_SITE)) {
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                        }
                        val asset = when {
                            grid -> "grid.js"
                            network || card -> "payment-layout.js"
                            workbench && target.url != SCHOOL_MAIL -> "workbench.js"
                            else -> null
                        }
                        val pageScript = if (asset == null) null else {
                            pageScope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
                                try {
                                    context.assets.open(asset).bufferedReader().use { it.readText() }
                                } catch (_: java.io.IOException) {
                                    null // Keep the service usable if its optional script is missing.
                                }
                            }
                        }
                        settings.restrictLocalAccess()
                        cookies.setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : CampusClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView, request: WebResourceRequest
                            ): Boolean {
                                val url = request.url.toString()
                                val upgraded = mainFrameUrl(url)
                                if ((payment || network) && request.url.scheme !in listOf("https", "http")) {
                                    val link = walletLink(view.url.orEmpty(), url)
                                    if (link != null && web === view && wallet == null) wallet = link
                                    else if (link == null && request.isForMainFrame) android.widget.Toast.makeText(context, "无法打开此支付链接", android.widget.Toast.LENGTH_SHORT).show()
                                    return true
                                }
                                if (!request.isForMainFrame) return request.url.scheme !in setOf("https", "about", "data", "blob")
                                if (blockedWorkPage(url)) return true
                                if (!permits(upgraded)) {
                                    if (!restricted && !network && !target.login && request.hasGesture() && safeHttps(url)) {
                                        externalPage = url
                                        return true
                                    }
                                    pageError("目标页面不在支持范围内。")
                                    return true
                                }
                                if (url == upgraded) return false
                                view.loadUrl(upgraded)
                                return true
                            }

                            override fun onPageStarted(
                                view: WebView, url: String, icon: android.graphics.Bitmap?
                            ) {
                                loading = true
                                loginTabs = false
                                if (blockedWorkPage(url)) {
                                    view.stopLoading()
                                    return
                                }
                                if (!permits(url)) {
                                    view.stopLoading()
                                    pageError("跳转页面不在支持范围内。")
                                    return
                                }
                                // Some navigations skip shouldOverrideUrlLoading.
                                val upgraded = mainFrameUrl(url)
                                if (upgraded != url) view.loadUrl(upgraded)
                            }

                            override fun onReceivedError(
                                view: WebView, request: WebResourceRequest, error: WebResourceError
                            ) { if (request.isForMainFrame) {
                                pageError("网页连接错误（${error.errorCode}）。")
                            } }

                            override fun onReceivedHttpError(
                                view: WebView, request: WebResourceRequest, response: WebResourceResponse
                            ) { if (request.isForMainFrame) {
                                pageError("服务返回 HTTP ${response.statusCode}。")
                            } }

                            private fun fitPage(view: WebView, url: String) {
                                if (view !== web || failed || view.url != url) return
                                applyAppearance(view, url)
                                if (account && url.startsWith("https://kys.zzuli.edu.cn/authentication/")) {
                                    view.evaluateJavascript(ACCOUNT_STYLE, null)
                                    if (target.title == "修改手机号") view.evaluateJavascript(OPEN_PHONE_FORM, null)
                                }
                                if (target.title == "校历查询" && url.startsWith(INFO_SITE)) {
                                    view.evaluateJavascript("""(() => {
                                        if (location.origin !== 'https://info.zzuli.edu.cn' ||
                                            document.getElementById('campus-calendar')) return;
                                        const css = document.createElement('style');
                                        css.id = 'campus-calendar';
                                        css.textContent = 'body{margin:0!important}body,body div,body table,body td,body p,body img{max-width:100%!important;min-width:0!important;box-sizing:border-box}body img{height:auto!important;object-fit:contain}body table{width:100%!important;table-layout:fixed}body td,body p,body h1,body h2{white-space:normal!important;overflow-wrap:anywhere}';
                                        document.head.appendChild(css);
                                    })()""", null)
                                }
                                if (pageScript == null) return
                                if (grid) {
                                    if (!url.startsWith("https://grid.zzuli.edu.cn/")) return
                                } else if (workbench) {
                                    val page = Uri.parse(url)
                                    if (page.scheme != "https" || page.host?.endsWith(".zzuli.edu.cn") != true ||
                                        page.host == "kys.zzuli.edu.cn") return
                                } else if (!usesPaymentLayout(target.title, url)) return
                                pageScope.launch {
                                    val script = pageScript.await() ?: return@launch
                                    if (web === view && !failed && view.url == url) view.evaluateJavascript(script, null)
                                }
                            }

                            override fun onPageCommitVisible(view: WebView, url: String) {
                                fitPage(view, url)
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                if (view !== web || failed || url != view.url) return
                                loading = false
                                fitPage(view, url)

                                if (payment && Uri.parse(url).host == "hub.17wanxiao.com") {
                                    fun checkResponse() {
                                        if (view !== web || view.url != url || failed) return
                                        view.evaluateJavascript(
                                            """location.origin === 'https://hub.17wanxiao.com' &&
                                                /请求处理错误|请求错误|链接已过期/.test(document.body?.innerText || '')"""
                                        ) { reply ->
                                            if (view === web && view.url == url && reply == "true")
                                                pageError("服务提示请求错误，请检查个人链接或稍后再试。")
                                        }
                                    }
                                    checkResponse()
                                    view.postDelayed({ checkResponse() }, 1600L)
                                    view.postDelayed({ checkResponse() }, 4500L)
                                }
                                if (!target.login) return
                                val page = Uri.parse(url)
                                if (page.scheme != "https") return
                                if (page.authority == "kys.zzuli.edu.cn" && !exchanging) {
                                    if (page.path == "/cas/login") view.evaluateJavascript(LOGIN_STYLE) { hasTabs ->
                                        if (view === web && view.url == url) loginTabs = hasTabs == "true"
                                    }
                                    view.evaluateJavascript(
                                        "!!document.body && document.body.innerText.includes('登录成功')"
                                    ) { if (view === web && it == "true" && view.url == url) confirmed = true }
                                }
                                if (page.authority == "portal.zzuli.edu.cn" &&
                                    (page.path.isNullOrEmpty() || page.path == "/")) exchanging = true
                            }
                        }
                        val first = mainFrameUrl(target.url)
                        if (permits(first)) loadUrl(first) else {
                            pageError("不支持的网页地址")
                            if (!target.login && !restricted && !network && safeHttps(target.url)) externalPage = target.url
                        }
                    }
                },
                update = { view -> applyAppearance(view, view.url) },
                onReset = null,
                onRelease = {
                    if (web === it) web = null
                    it.webViewClient = WebViewClient()
                    it.stopLoading()
                    it.onPause()
                    if (restricted) it.clearHistory()
                    it.removeAllViews()
                    it.destroy()
                }
            )
            // Keep the WebView at a stable position while the page loads.
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
