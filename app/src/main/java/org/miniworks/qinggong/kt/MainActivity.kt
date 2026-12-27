package org.miniworks.qinggong.kt

import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.*
import kotlin.coroutines.resume

enum class Appearance(val label: String) {
    System("跟随系统"), Light("浅色"), Dark("深色")
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Outlined.Home),
    Info("综合信息", Icons.AutoMirrored.Outlined.List),
    Teaching("智慧教学", Icons.Outlined.DateRange),
    Services("一网通办", Icons.Outlined.Build),
    Profile("个人中心", Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val cookies = CookieManager.getInstance().apply { setAcceptCookie(true) }
        val portal = Portal(cookies)
        setContent {
            var appearance by remember {
                mutableStateOf(Appearance.entries.find {
                    it.name == prefs.getString("appearance", null)
                } ?: Appearance.System)
            }
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(bars, bars)
            }
            CampusTheme(dark) {
                App(portal, appearance) {
                    appearance = it
                    prefs.edit().putString("appearance", it.name).apply()
                }
            }
        }
    }
}

@Composable
private fun App(portal: Portal, appearance: Appearance, onAppearance: (Appearance) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var subpage by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<WebTarget?>(null) }
    var profile by remember { mutableStateOf<Profile?>(null) }
    var messageRevision by remember { mutableIntStateOf(0) }
    var messageText by remember { mutableStateOf<Pair<String, String>?>(null) }
    var workbench by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val library = remember { ServiceLibrary(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var payment by remember { mutableStateOf<String?>(null) }
    var external by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf(false) }
    var balanceJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var paymentJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val app = context.applicationContext
    val gate = remember { SessionGate() }
    val guest = remember { PowerStore(app) }
    var power by remember { mutableStateOf(guest) }
    var session by remember { mutableStateOf<Session?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }
    var verifyJob by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    val preferences = remember { context.getSharedPreferences("settings", 0) }
    fun detach(): List<Job> {
        gate.invalidate()
        portal.expired = null
        val jobs = listOfNotNull(authJob, verifyJob, balanceJob, paymentJob)
        jobs.forEach { it.cancel() }
        opening = false
        power = guest
        session = null
        profile = null
        workbench = false
        messageText = null
        payment = null
        external = null
        sheet = null
        generation++
        return jobs
    }
    val login: () -> Unit = {
        if (!signingOut && sheet != loginTarget) {
            detach()
            session = Session.SignedOut
            sheet = loginTarget
        }
    }
    fun notice(text: String) {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    }
    fun requireSession(): Boolean {
        if (signingOut || session == null) { notice("正在确认校园账号，请稍候"); return false }
        if (!power.ready()) { login(); return false }
        return true
    }
    val open: (String, String) -> Unit = { title, url ->
        sheet = WebTarget(title, url)
    }
    fun readMessage(title: String, detail: MessageDetail, unread: Boolean) {
        if (detail.url != null) sheet = WebTarget("系统消息", detail.url, workbench = true)
        else messageText = title to detail.content
        val version = generation
        if (unread && detail.code != null) scope.launch {
            val updated = portal.markRead(detail.code)
            if (generation != version) return@launch
            if (updated) messageRevision++
            else android.widget.Toast.makeText(context, "已读状态未同步，请稍后重试", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    fun showPayment(title: String, url: String) {
        if (!power.ready() || paymentLink(url, title == "校园卡") == null) return
        payment = null
        sheet = WebTarget(title, url, electricity = title == "宿舍购电", service = true)
    }
    fun launch(service: Service) {
        val name = service.name
        library.visit(name)
        when {
            name == "宿舍购电" || name == "校园卡" -> {
                if (opening || !requireSession()) return
                val store = power
                balanceJob?.cancel()
                opening = true
                paymentJob = scope.launch {
                    val card = name == "校园卡"
                    try {
                        val entry = store.entry(card)
                        ensureActive()
                        if (power !== store || !store.ready()) return@launch
                        if (entry == null) payment = name else showPayment(name, entry)
                    } finally { if (power === store) opening = false }
                }
            }
            service.url.isBlank() -> external = name
            else -> sheet = WebTarget(name, service.url, service = true)
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    var reloadTable by remember { mutableIntStateOf(0) }
    val files = LocalContext.current.filesDir
    var table by remember { mutableStateOf<Timetable?>(null) }
    fun checkPower(manual: Boolean) {
        if (power.refreshing || opening || signingOut) return
        if (session != Session.SignedIn) {
            if (manual) requireSession()
            return
        }
        if (!requireSession()) return
        val store = power
        checked = true
        store.refreshing = true
        if (manual) store.refreshNote = null
        balanceJob = scope.launch {
            try {
                val outcome = try { refreshPower(context, portal, store) }
                    catch (ex: kotlinx.coroutines.CancellationException) { throw ex }
                    catch (_: Exception) { PowerResult.Unavailable }
                if (power === store && store.ready() && manual && outcome != PowerResult.Updated) {
                    power.refreshNote = outcome.note
                }
            } finally { if (power === store) store.refreshing = false }
        }
    }
    LaunchedEffect(session) {
        if (session == Session.SignedIn && !checked) checkPower(false)
    }
    fun removeTable(): Boolean {
        val file = java.io.File(files, "timetable.json")
        if (file.exists() && !file.delete()) {
            android.widget.Toast.makeText(context, "无法删除本机课表", android.widget.Toast.LENGTH_LONG).show()
            return false
        }
        table = null
        context.scheduleLesson(null)
        reloadTable++
        return true
    }
    fun logout(switch: Boolean) {
        if (signingOut) return
        signingOut = true
        val old = power
        val jobs = detach()
        session = Session.SignedOut
        preferences.edit().putBoolean("signedOut", true).apply()
        removeTable()
        library.clearAccount()
        forgetMessageNotice(context)
        subpage = null
        settings = false
        checked = false
        scope.launch {
            jobs.joinAll()
            old.erase()
            android.webkit.WebStorage.getInstance().deleteAllData()
            android.webkit.WebView(context).apply {
                clearHistory()
                clearCache(true)
                clearFormData()
                destroy()
            }
            val manager = CookieManager.getInstance()
            suspendCancellableCoroutine<Unit> { continuation ->
                manager.removeAllCookies { if (continuation.isActive) continuation.resume(Unit) }
            }
            manager.flush()
            signingOut = false
            if (switch) login()
        }
    }
    fun restoreSession() {
        if (signingOut) return
        val jobs = detach()
        val epoch = gate.invalidate()
        authJob = scope.launch {
            jobs.joinAll()
            var cookie = portal.sessionCookie()
            var status = if (cookie == null) Session.SignedOut else portal.check()
            if (status != Session.SignedIn && portal.hasCasTicket()) {
                status = ensurePortalSession(context, portal)
                cookie = portal.sessionCookie()
            }
            if (status == Session.SignedOut) {
                if (gate.current(epoch)) login()
                return@launch
            }
            if (!gate.current(epoch)) return@launch
            if (status != Session.SignedIn || cookie == null) {
                session = Session.Unknown
                notice("校园登录状态暂时无法确认")
                return@launch
            }
            var access = try {
                gate.authorize(epoch, { portal.sessionCookie() == cookie }, portal::identity) {
                    schoolEntries(portal)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (access == null && gate.current(epoch) && portal.hasCasTicket()) {
                val recovered = ensurePortalSession(context, portal)
                cookie = portal.sessionCookie()
                if (recovered == Session.SignedIn && cookie != null && gate.current(epoch)) {
                    access = try {
                        gate.authorize(epoch, { portal.sessionCookie() == cookie }, portal::identity) {
                            schoolEntries(portal)
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
            }
            if (!gate.current(epoch)) return@launch
            if (access == null) {
                session = Session.Unknown
                notice("校园账号未核实，请重新登录")
                return@launch
            }
            portal.expired = { sid ->
                if (gate.current(epoch) && portal.sessionCookie() == sid && verifyJob?.isActive != true) {
                    verifyJob = scope.launch {
                        val refreshed = ensurePortalSession(context, portal)
                        if (!gate.current(epoch)) return@launch
                        when (refreshed) {
                            Session.SignedIn -> {
                                val newCookie = portal.sessionCookie()
                                if (newCookie != null) {
                                    cookie = newCookie
                                    notice("校园登录已自动续期")
                                }
                            }
                            Session.SignedOut -> {
                                session = Session.SignedOut
                                notice("校园登录已过期，请重新登录")
                            }
                            Session.Unknown -> notice("校园网络暂时不可用，登录状态已保留")
                        }
                    }
                }
            }
            val store = PowerStore(app, access)
            store.restore()
            ensureActive()
            if (!access.valid()) {
                if (gate.current(epoch)) session = Session.Unknown
                return@launch
            }
            preferences.edit().remove("signedOut").apply()
            power = store
            session = Session.SignedIn
            generation++
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val store = power
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && store.access != null && !signingOut) {
                verifyJob?.cancel()
                verifyJob = scope.launch {
                    val owner = portal.identity()?.let(::ownerId)
                    if (power !== store) return@launch
                    if (!store.ready()) return@launch
                    if (owner != null) {
                        if (owner != store.access.owner) logout(false)
                    } else {
                        val status = ensurePortalSession(context, portal)
                        if (power !== store) return@launch
                        if (status == Session.SignedIn) {
                            val again = portal.identity()?.let(::ownerId)
                            if (again != null && again != store.access.owner) logout(false)
                        } else if (status == Session.SignedOut) {
                            session = Session.SignedOut
                        }
                    }
                }
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                CookieManager.getInstance().flush()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            gate.invalidate()
            portal.expired = null
        }
    }
    LaunchedEffect(generation, reloadTable) { table = loadTimetable(files) }
    LaunchedEffect(table) { table?.let { context.scheduleLesson(it) } }
    var news by remember { mutableStateOf<HomeNews?>(null) }
    LaunchedEffect(Unit) {
        if (preferences.getBoolean("signedOut", false)) session = Session.SignedOut
        else restoreSession()
    }
    LaunchedEffect(generation, refresh) {
        news = null
        news = portal.news() ?: HomeNews(emptyList(), emptyList())
    }
    MessageNotices(portal, session == Session.SignedIn, generation, messageRevision)
    BackHandler(tab == Tab.Info && !settings && sheet == null) { tab = Tab.Home }
    val settingsBack: () -> Unit = { if (subpage == null) settings = false else subpage = null }
    BackHandler(settings && sheet == null) { settingsBack() }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = settings,
            modifier = if (sheet != null || scanning || workbench || profile != null) Modifier.clearAndSetSemantics {} else Modifier,
            transitionSpec = {
                if (targetState) {
                    slideInHorizontally(motion()) { it } togetherWith
                        slideOutHorizontally(motion()) { -it / 4 }
                } else {
                    (slideInHorizontally(motion()) { -it / 4 } togetherWith
                        slideOutHorizontally(motion()) { it }).apply { targetContentZIndex = -1f }
                }
            },
            label = "设置"
        ) { showSettings ->
            if (showSettings) {
                key(subpage) {
                    Page(subpage ?: "设置", onBack = settingsBack) {
                        when (subpage) {
                            "通知设置" -> NotificationSettings(table)
                            "清除缓存" -> CacheSettings(power, table != null, { balanceJob?.cancel(); power.clear() }) { removeTable() }
                            "通用设置" -> GeneralSettings(appearance, onAppearance, power, library) { name ->
                                if (name == "上网缴费") launch(hotServices.first { it.name == name })
                                else if (requireSession()) payment = name
                            }
                            "关于我们" -> AboutSettings { subpage = it }
                            "意见反馈" -> ProjectFeedback()
                            "版本更新" -> ProjectUpdate()
                            "文件管理" -> FileSettings(power, table != null) { removeTable() }
                            else -> Settings(session == Session.SignedIn, { subpage = it }, login, ::logout, open)
                        }
                    }
                }
            } else key(tab, generation) {
                if (tab == Tab.Teaching) {
                    CoursesScreen(table, { table = it }, { reloadTable++ },
                        sync = { sheet = timetableTarget }, open = open) {
                        TabBar(tab) { tab = it }
                    }
                } else Page(
                    tab.label,
                    onBack = if (tab == Tab.Info) ({ tab = Tab.Home }) else null,
                    onLogin = if (session == null || session == Session.SignedIn) null else login,
                    onSettings = if (tab == Tab.Profile) ({ settings = true }) else null,
                    onScan = if (tab == Tab.Home) ({ scanning = true }) else null,
                    bottomBar = { TabBar(tab) { tab = it } },
                    feed = if (tab == Tab.Info) { state, title -> NewsScreen(portal, state, title, open) } else null
                ) {
                    when (tab) {
                        Tab.Home -> Home(portal, news, table, power, { launch(Service("宿舍购电", "")) },
                            { checkPower(true) }, { refresh++ }, open,
                            onMore = { tab = Tab.Info }, onCourses = { tab = Tab.Teaching })
                        Tab.Info -> Unit // Uses the lazy feed above.
                        Tab.Teaching -> Unit
                        Tab.Services -> ServicesScreen(portal, session == Session.SignedIn, library, ::launch)
                        Tab.Profile -> key(generation) {
                            ProfileScreen(portal, session, login, { settings = true }, messageRevision, ::readMessage, { profile = it }) { workbench = true }
                        }
                    }
                }
            }
        }
        profile?.let { PersonalInfo(it, portal) { profile = null } }
        messageText?.let { (title, body) ->
            androidx.compose.material3.AlertDialog(onDismissRequest = { messageText = null },
                title = { androidx.compose.material3.Text(title) },
                text = { androidx.compose.material3.Text(android.text.Html.fromHtml(body, 0).toString()
                    .ifBlank { "该消息仅提供标题" }, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextAction("关闭") { messageText = null } })
        }
        if (workbench) WorkbenchScreen(portal, sheet == null, close = { workbench = false },
            login = { workbench = false; login() }, revision = messageRevision, read = ::readMessage,
            open = { title, url -> sheet = WebTarget(title, url, workbench = true) })
        if (scanning) LoginScanner({ scanning = false }) {
            scanning = false
            sheet = WebTarget("扫码登录确认", it)
        }
        val bound = power
        payment?.takeIf { bound.ready() }?.let { name ->
            key(bound) {
                PowerWindow(bound, name == "校园卡", library, { payment = null }) {
                    if (power === bound && bound.ready()) showPayment(name, it)
                }
            }
        }
        external?.let { name ->
            val intent = context.packageManager.getLaunchIntentForPackage("io.cordova.zhqy")
            androidx.compose.material3.AlertDialog(onDismissRequest = { external = null },
                title = { androidx.compose.material3.Text(name) },
                text = { androidx.compose.material3.Text(if (intent == null) "未安装 i 轻工大。"
                    else "当前目录未提供独立链接。请打开 i 轻工大，在一网通办中搜索「$name」。") },
                confirmButton = { if (intent != null) TextAction("打开 i 轻工大") {
                    external = null
                    context.startActivity(intent)
                } }, dismissButton = { TextAction("关闭") { external = null } })
        }
        key(generation) {
            WebSheet(sheet, library, onClose = { sheet = null }, onPower = { reading ->
                if (power !== bound || !bound.ready()) false else {
                    val owner = portal.identity()?.let(::ownerId)
                    currentCoroutineContext().ensureActive()
                    power === bound && owner != null && owner == bound.access?.owner && bound.save(reading)
                }
            }, onSynced = {
                table = it
                sheet = null
            }, onLanded = {
                sheet = null
                settings = false
                subpage = null
                restoreSession()
            })
        }
    }
}
