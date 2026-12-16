package org.miniworks.qinggong.kt

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import java.math.RoundingMode
import android.net.Uri
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume

internal const val CLOUD_BILLS = "https://h5cloud.17wanxiao.com:18443/CloudPayment/bill/type.do"
private const val cloud = "h5cloud.17wanxiao.com"
private const val hub = "hub.17wanxiao.com"

internal fun trustedNavigation(raw: String, power: Boolean): Boolean {
    val u = raw.toHttpUrlOrNull() ?: return false
    if (!u.isHttps || '\\' in raw || raw.any { it.isISOControl() } ||
        u.username.isNotEmpty() || u.password.isNotEmpty()) return false
    if (u.host == "kys.zzuli.edu.cn" && u.port == 443 && u.encodedPath.startsWith("/cas/")) return true
    return power && ((u.host == cloud && u.port in setOf(443, 18443)) ||
        (u.host in setOf(hub, "open.17wanxiao.com", "ecardh5.17wanxiao.com") && u.port == 443))
}

internal data class PowerReading(val kwh: String?, val yuan: String?, val time: Long, val manual: Boolean = false, val room: String = "") {
    val stamp: String get() = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    fun energy(rate: String): String {
        if (kwh != null) return "$kwh 度"
        val money = yuan?.toBigDecimalOrNull() ?: return "—"
        val price = rate.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return "—"
        return "约 ${money.divide(price, 2, RoundingMode.HALF_UP)} 度"
    }
    fun amount(rate: String): String {
        if (yuan != null) return "$yuan 元"
        val units = kwh?.toBigDecimalOrNull() ?: return "—"
        val price = rate.toBigDecimalOrNull() ?: return "—"
        return "约 ${(units * price).setScale(2, RoundingMode.HALF_UP)} 元"
    }
}

private val number = Regex("""-?\d{1,7}(?:\.\d{1,4})?""")
internal fun reading(text: String, now: Long): PowerReading? {
    fun value(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).find(text)
        ?.groupValues?.get(1)?.takeIf(number::matches)
    val energy = value("""剩余电量\s*[:：]?\s*(-?\d+(?:\.\d+)?)\s*(?:度|千瓦时|kWh)""")
        ?: value("""剩余电量\s*[(（](?:度|千瓦时|kWh)[)）]\s*[:：]?\s*(-?\d+(?:\.\d+)?)(?![\d.,]|[ \t]*元)""")
    val money = value("""(?:^|\s|电费)余额\s*[:：]?\s*[¥￥]?\s*(-?\d+(?:\.\d+)?)\s*元""")
        ?: value("""(?:^|\s|电费)余额\s*[(（]元[)）]\s*[:：]?\s*[¥￥]?\s*(-?\d+(?:\.\d+)?)(?![\d.,]|[ \t]*(?:度|千瓦时|kWh))""")
    return if (energy == null && money == null) null else PowerReading(energy, money, now,
        room = text.lineSequence().firstOrNull { it.startsWith("房间：") }?.drop(3)?.take(80).orEmpty())
}

internal enum class PowerResult(val note: String) {
    NoEntry("尚未取得个人缴费入口，请点宿舍购电配置。"),
    ChooseRoom("请在宿舍购电中确认房间后再刷新。"),
    Waiting("请选择缴费房间。若未跳转，请依次选择「预付费」「宿舍购电」。"),
    Unavailable("缴费项目不可用，请检查登录状态或在设置中更新入口。"),
    Timeout("暂未读到电量。选好房间后可再次读取。"),
    Updated("已更新首页电量。更换房间后请再次读取。")
}

internal suspend fun observePower(view: WebView, save: suspend (PowerReading) -> Boolean, room: String? = null): PowerResult {
    return withTimeoutOrNull(20_000L) {
        readPower(view, save, room)
    } ?: PowerResult.Timeout
}

private suspend fun readPower(view: WebView, save: suspend (PowerReading) -> Boolean, room: String?): PowerResult {
    val script = withContext(Dispatchers.IO) {
        view.context.assets.open("electricity.js").bufferedReader().use { it.readText() }
    }
    val previous = room?.takeIf { it.isNotBlank() }?.let { JsonPrimitive(it).toString() } ?: "null"
    while (true) {
        delay(850L)
        val url = view.url ?: continue
        val u = url.toHttpUrlOrNull() ?: continue
        if (u.host != cloud || !trustedNavigation(url, true) || u.encodedPath !in powerPages) continue
        val raw = suspendCancellableCoroutine<String?> { pending ->
            view.evaluateJavascript("(() => { const previousRoom = $previous; return ($script\n); })()") { if (pending.isActive) pending.resume(it) }
        }
        if (raw == null || raw == "null" || view.url != url) continue
        val text = (Json.parseToJsonElement(raw) as? JsonPrimitive)?.contentOrNull ?: continue
        if (text == "choose-room") return PowerResult.ChooseRoom
        if (text == "unavailable") return PowerResult.Unavailable
        val result = reading(text, System.currentTimeMillis()) ?: continue
        return if (save(result)) PowerResult.Updated else PowerResult.Unavailable
    }
}

internal const val DEFAULT_RATE = "0.568"
internal class PowerStore(private val context: Context, val access: Grant? = null) {
    private val prefs = context.getSharedPreferences("power-" + (access?.owner ?: "guest"), Context.MODE_PRIVATE)
    fun ready() = access?.valid() == true
    val discovered get() = access?.entries is SchoolEntries.Pair && ready()
    suspend fun restore() {
        val present = links?.fields()
        if (!ready()) return
        saved = present.orEmpty()
        refreshNote = when {
            present == null -> "本机缴费配置不可读，请重新配置。"
            access?.entries == SchoolEntries.Missing && saved.size < 2 && config == null ->
                "学校未返回完整入口，未配置的服务需手动添加。"
            else -> null
        }
    }
    suspend fun erase() {
        forgetConfig()
        saved = emptySet()
        clear()
        links?.erase()
    }
    var price by mutableStateOf(prefs.getString("price", DEFAULT_RATE) ?: DEFAULT_RATE)
        private set
    fun updateRate(value: String): Boolean {
        if (!number.matches(value) || value.toBigDecimal().signum() <= 0) return false
        price = value
        prefs.edit().putString("price", price).apply()
        return true
    }
    var refreshing by mutableStateOf(false)
    var refreshNote by mutableStateOf<String?>(null)
    private val links = access?.let { PaymentLinks(context, it) }
    var saved by mutableStateOf(emptySet<Boolean>())
        private set

    suspend fun rememberLink(card: Boolean, raw: String): Boolean {
        if (links?.saveAll(mapOf(card to raw)) != true || !ready()) return false
        saved = saved + card
        return true
    }

    suspend fun forgetLink(card: Boolean): Boolean {
        if (links?.saveAll(mapOf(card to null)) != true || !ready()) return false
        saved = saved - card
        return true
    }

    var config by mutableStateOf(prefs.getString("document", null))
        private set

    fun forgetConfig() {
        config?.let { stored ->
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(stored),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        config = null
        prefs.edit().remove("document").apply()
    }

    suspend fun entry(card: Boolean): String? {
        if (access == null || !ready()) return null
        val file = config?.let(Uri::parse)
        val entry = resolveEntry(card, saved, { links?.read(card) },
            if (file == null) null else suspend { readEntries(file) }, access.entries)
        currentCoroutineContext().ensureActive()
        return entry?.takeIf { ready() }
    }

    suspend fun readEntries(uri: Uri): Map<Boolean, String> = withContext(Dispatchers.IO) {
        if (!ready() || uri.scheme != "content") return@withContext emptyMap()
        try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                val buf = CharArray(16385)
                var n = 0
                while (n < buf.size) {
                    val count = it.read(buf, n, buf.size - n)
                    if (count <= 0) break
                    n += count
                }
                if (n == buf.size) null else paymentEntries(String(buf, 0, n))
            }.orEmpty()
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { emptyMap() }
    }

    fun associate(uri: Uri): Boolean {
        if (!ready() || uri.scheme != "content") return false
        val resolver = context.contentResolver
        val retained = runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        }.getOrDefault(false)
        if (!retained) return false
        if (uri.toString() != config) {
            forgetConfig()
            config = uri.toString()
            prefs.edit().putString("document", config).apply()
        }
        return true
    }

    suspend fun importMissing(entries: Map<Boolean, String>): Boolean {
        val missing = entries.filterKeys { it !in saved }
        if (links?.saveAll(missing) != true || !ready()) return false
        saved = saved + missing.keys
        return true
    }

    var reading by mutableStateOf(if (ready() && prefs.contains("at")) PowerReading(
        prefs.getString("kwh", null), prefs.getString("yuan", null),
        prefs.getLong("at", 0), prefs.getBoolean("manual", false), prefs.getString("room", "").orEmpty()) else null)
        private set
    fun save(value: PowerReading): Boolean = access?.commit {
        prefs.edit().putString("kwh", value.kwh).putString("yuan", value.yuan)
            .putString("room", value.room).putLong("at", value.time).putBoolean("manual", value.manual).apply()
        refreshNote = null
        reading = value
    } ?: false
    fun clear() { refreshNote = null; prefs.edit().remove("at").remove("kwh").remove("yuan").remove("room").remove("manual").apply(); reading = null }
}


@Composable
internal fun PowerCard(store: PowerStore, show: () -> Unit, refresh: () -> Unit) {
    val data = if (store.ready()) store.reading else null
    Group("宿舍电费", action = {
        if (store.refreshing) Box(Modifier.size(44.dp), Alignment.Center) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else Box(Modifier.action("刷新电费余额", refresh), Alignment.Center) {
            Icon(Icons.Outlined.Refresh, null, Modifier.size(21.dp), colors.primary)
        }
        if (data != null) TextAction("宿舍购电", onClick = show)
    }) {
        store.refreshNote?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = colors.secondaryText, style = Type.footnote) }
        if (data == null) {
            GroupRow(Modifier.action("宿舍购电", show)) {
                val tint = colors.primary
                Canvas(Modifier.size(25.dp)) {
                    val unit = size.width / 24f
                    val bolt = Path().apply {
                        moveTo(14.25f * unit, 2 * unit)
                        lineTo(4.5f * unit, 13.2f * unit)
                        lineTo(11 * unit, 13.2f * unit)
                        lineTo(9.75f * unit, 22 * unit)
                        lineTo(19.5f * unit, 10.8f * unit)
                        lineTo(13 * unit, 10.8f * unit)
                        close()
                    }
                    drawPath(bolt, tint, style = Stroke(1.9f * unit, join = StrokeJoin.Round))
                }
                Column(Modifier.weight(1f)) {
                    Text("宿舍购电")
                    Text("选择缴费房间，查看电量和金额", style = Type.footnote, color = colors.secondaryText)
                }
                Chevron()
            }
        } else {
            val energy = data.energy(store.price)
            val amount = data.amount(store.price)
            Column(Modifier.fillMaxWidth().action("宿舍购电，$energy，$amount", show)
                .padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (data.room.isNotBlank()) {
                    Text(data.room, style = Type.subhead, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(if (data.kwh == null) "折合电量" else "剩余电量",
                            style = Type.footnote, color = colors.secondaryText)
                        Text(energy, style = Type.title3)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (data.yuan == null) "折合金额" else "电费余额",
                            style = Type.footnote, color = colors.secondaryText)
                        Text(amount, style = Type.title3)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Hairline()
                Text((if (data.manual) "手动记录" else "上次查询") + " · " + data.stamp +
                    if (data.yuan == null || data.kwh == null) " · ${store.price} 元/度" else "",
                    Modifier.padding(top = 9.dp), style = Type.caption1, color = colors.secondaryText)
            }
        }
    }
}

@Composable
internal fun PowerWindow(store: PowerStore, card: Boolean, library: ServiceLibrary,
    close: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val name = if (card) "校园卡" else "宿舍购电"
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var linkEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var room by remember { mutableStateOf(store.reading?.room.orEmpty()) }
    var pending by remember { mutableStateOf<Map<Boolean, String>>(emptyMap()) }
    var replacing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            pending = emptyMap()
            val entries = store.readEntries(uri)
            if (!store.ready()) { busy = false; return@launch }
            val names = entries.keys.joinToString("、") { if (it) "校园卡" else "宿舍购电" }
            message = when {
                entries.isEmpty() -> "文件不可读或缺少有效入口，请检查配置。"
                replacing && card !in entries -> "文件缺少有效的${name}入口，已保留原配置。"
                replacing -> {
                    pending = mapOf(card to entries.getValue(card))
                    "仅替换本机保存的${name}入口，其他服务保持不变。"
                }
                store.associate(uri) -> "已关联：$names。请打开入口验证服务是否可用。"
                entries.keys.all { it in store.saved } -> "对应入口已有本机配置。"
                else -> {
                    pending = entries.filterKeys { it !in store.saved }
                    "系统未保留文件授权。可将未配置的入口加密保存到本机，文件更新后需重新导入。"
                }
            }
            busy = false
        }
    }
    Dialog(close, properties = DialogProperties(securePolicy =
        if (linkEditor) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = Type.title2)
                FavoriteButton(library, name)
                TextAction("关闭", onClick = close)
            }
            Text(EDITION, style = Type.footnote, color = colors.secondaryText)
            val data = store.reading
            if (!card && data != null && !linkEditor) {
                Text("${data.energy(store.price)} · ${data.amount(store.price)}", style = Type.title3)
                Text((if (data.manual) "手动记录 · " else "上次查询 · ") + data.stamp,
                    color = colors.secondaryText, style = Type.footnote)
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (pending.isNotEmpty()) {
                Text(message.orEmpty(), Modifier.padding(vertical = 12.dp), style = Type.subhead,
                    color = colors.secondaryText)
                Text(pending.keys.joinToString("、") { if (it) "校园卡" else "宿舍购电" },
                    style = Type.headline)
                TextAction(if (replacing) "确认更新$name" else "加密导入到本机", Modifier.fillMaxWidth()) {
                    if (!busy) scope.launch {
                        busy = true
                        val ok = if (replacing) store.rememberLink(card, pending.getValue(card))
                            else store.importMissing(pending)
                        if (ok) {
                            message = if (replacing) "已更新${name}入口。" else "已加密导入，可直接打开。"
                            pending = emptyMap()
                        } else message = "未能保存，请重试。"
                        busy = false
                    }
                }
                Hairline()
                TextAction("取消", Modifier.fillMaxWidth()) { pending = emptyMap(); message = null }
            } else if (linkEditor) {
                PaymentEditor(store, name, card, open) { saved ->
                    linkEditor = false
                    if (saved) message = "已加密保存。下次可直接打开「$name」。"
                }
            } else if (editing) {
                OutlinedTextField(room, { room = it.take(80) }, singleLine = true, label = { Text("缴费房间（可选）") })
                OutlinedTextField(amount, { amount = it.take(12) }, singleLine = true,
                    label = { Text("剩余电量（度）") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                TextAction("保存读数", Modifier.fillMaxWidth()) {
                    if (number.matches(amount)) {
                        if (store.save(PowerReading(amount, null, System.currentTimeMillis(), true, room.trim())))
                            close() else message = "登录已失效，请重新登录。"
                    } else message = "请输入有效的电量数字。"
                }
                TextAction("取消", Modifier.fillMaxWidth()) { editing = false; message = null }
            } else {
                Text(message ?: if (store.discovered) "学校已返回入口。手动配置优先使用。" else if (card) "未获取到个人校园卡入口。请关联自己的配置文件、输入个人链接，或在 i 轻工大中打开。" else "学校未提供可用的个人购电入口。请关联自己的配置文件或输入个人链接。",
                    Modifier.padding(vertical = 12.dp), style = Type.subhead, color = colors.secondaryText)
                if (card in store.saved || store.config != null || store.discovered) {
                    Hairline()
                    TextAction("打开已配置的入口", Modifier.fillMaxWidth()) {
                        scope.launch {
                            val entry = store.entry(card)
                            if (entry == null) message = "未找到可用的${name}入口，请重新配置。" else open(entry)
                        }
                    }
                }
                Hairline()
                TextAction("打开 i 轻工大", Modifier.fillMaxWidth()) {
                    val intent = context.packageManager.getLaunchIntentForPackage("io.cordova.zhqy")
                    if (intent != null) { context.startActivity(intent); close() }
                    else message = "未安装 i 轻工大。"
                }
                Hairline()
                TextAction(if (card in store.saved) "更换个人链接" else "输入个人链接", Modifier.fillMaxWidth()) {
                    message = null
                    linkEditor = true
                }
                if (card in store.saved) TextAction("移除已保存的个人链接", Modifier.fillMaxWidth()) {
                    scope.launch {
                        busy = true
                        message = if (store.forgetLink(card)) "已移除本机保存的${name}链接。" else "未能移除链接，请重试。"
                        busy = false
                    }
                }
                Hairline()
                TextAction(if (card in store.saved) "从文件更新$name" else "关联 payments.json", Modifier.fillMaxWidth()) {
                    replacing = card in store.saved
                    try { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    catch (_: android.content.ActivityNotFoundException) { message = "系统未提供文件选择器。" }
                }
                Text(if (card in store.saved) "选择新版 payments.json，仅更新当前服务。" else
                    "两项服务共用关联文件。下次打开时优先使用单独保存的个人链接。",
                    style = Type.footnote, color = colors.secondaryText)
                if (!card) TextAction("手动记录电量", Modifier.fillMaxWidth()) { editing = true; message = null }
                if (!card && data != null) TextAction("清除本机读数", Modifier.fillMaxWidth()) { store.clear(); close() }
            }
            if (editing) message?.let { Text(it, style = Type.footnote, color = colors.secondaryText) }
        }
    }
}

@Composable
private fun PaymentEditor(store: PowerStore, name: String, card: Boolean, open: (String) -> Unit, back: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Text("请使用你自己的${name}完整链接。仅本次打开不会保存链接。加密保存后，这台设备上的使用者可以直接打开，请勿在共用设备保存。",
        Modifier.padding(vertical = 12.dp), style = Type.footnote, color = colors.secondaryText)
    OutlinedTextField(input, { input = it; error = null }, singleLine = true,
        enabled = !saving, modifier = Modifier.fillMaxWidth(), isError = error != null,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        label = { Text("${name}链接") })
    fun submit(save: Boolean) {
        if (saving) return
        val url = paymentLink(input, card)
        if (url == null) {
            error = "请检查链接是否完整，并确认它属于「$name」。"
            return
        }
        if (!save) { open(url); return }
        saving = true
        scope.launch {
            if (store.rememberLink(card, url)) back(true)
            else error = "设备无法加密保存，可选择仅本次打开。"
            saving = false
        }
    }
    error?.let { Text(it, color = colors.error, style = Type.footnote) }
    TextAction(if (saving) "保存中…" else "加密保存到本机", Modifier.fillMaxWidth()) { submit(true) }
    Hairline()
    TextAction("仅本次打开", Modifier.fillMaxWidth()) { submit(false) }
    Hairline()
    TextAction("取消", Modifier.fillMaxWidth()) { if (!saving) back(false) }
}
