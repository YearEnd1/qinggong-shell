package org.miniworks.qinggong.kt

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun GeneralSettings(appearance: Appearance, onAppearance: (Appearance) -> Unit,
    power: PowerStore, library: ServiceLibrary, payment: (String) -> Unit) {
    val current = if (colors.background == Color.Black) Appearance.Dark else Appearance.Light
    Group("通用") {
        val follow = appearance == Appearance.System
        PreferenceSwitch(Appearance.System.label, follow) {
            onAppearance(if (it) Appearance.System else current)
        }
    }
    Spacer(Modifier.height(12.dp))
    Group("外观") {
        Segments(listOf(Appearance.Light, Appearance.Dark), current, { it.label }, onAppearance)
    }
    Spacer(Modifier.height(12.dp))
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        var rate by remember { mutableStateOf(power.price) }
        var error by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("电费单价") },
            text = {
                Column {
                    OutlinedTextField(rate, { rate = it.take(12); error = false }, singleLine = true,
                        label = { Text("元/度") }, isError = error,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(if (error) "请输入正数，最多四位小数" else "仅在没有电费余额时估算金额。默认 $DEFAULT_RATE 元/度。",
                        Modifier.padding(top = 8.dp), style = Type.footnote)
                }
            },
            confirmButton = { TextAction("保存") {
                if (power.updateRate(rate.trim())) editing = false else error = true
            } }, dismissButton = { TextAction("取消") { editing = false } })
    }
    Group("缴费") {
        Text(EDITION, Modifier.padding(16.dp), color = colors.secondaryText, style = Type.footnote)
        GroupRow(Modifier.action("修改电费单价") { editing = true }) {
            Text("电费单价", Modifier.weight(1f))
            Text("${power.price} 元/度", style = Type.subhead, color = colors.secondaryText)
            Chevron()
        }
        listOf("宿舍购电", "校园卡").forEach { name ->
            val card = name == "校园卡"
            val status by produceState("检查中", power, power.config, power.saved, card) {
                value = when {
                    !power.ready() -> "请登录"
                    card !in power.saved && power.config == null -> if (power.discovered) "学校已提供" else "未配置"
                    power.entry(card) == null -> "需配置"
                    card in power.saved -> "本机已保存"
                    else -> "文件已关联"
                }
            }
            Hairline(16)
            GroupRow(Modifier.action(name) { payment(name) }) {
                Text(name, Modifier.weight(1f))
                Text(status, style = Type.footnote, color = colors.secondaryText)
                Chevron()
            }
        }
        Hairline(16)
        GroupRow(Modifier.action("上网缴费") { payment("上网缴费") }) {
            Text("上网缴费", Modifier.weight(1f))
            Text("内置入口", style = Type.footnote, color = colors.secondaryText)
            Chevron()
        }
        if (power.config != null) {
            Hairline(16)
            TextAction("解除缴费配置文件关联", Modifier.fillMaxWidth(), power::forgetConfig)
        }
    }
    Spacer(Modifier.height(12.dp))
    Group("一网通办") {
        GroupRow {
            Text("我的收藏", Modifier.weight(1f))
            Text("${library.favorites.size} 项", style = Type.subhead, color = colors.secondaryText)
        }
        Hairline(16)
        GroupRow {
            Text("最近访问", Modifier.weight(1f))
            if (library.recent.isEmpty()) Text("暂无记录", style = Type.subhead, color = colors.secondaryText)
            else TextAction("清除记录", onClick = library::clearRecent)
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", 0) }
    var close by remember { mutableStateOf(prefs.getBoolean("closeOnBack", true)) }
    Group("网页") {
        PreferenceSwitch("侧滑关闭", close) {
            close = it
            prefs.edit().putBoolean("closeOnBack", it).apply()
        }
    }
    Text("开启后，侧滑返回会直接关闭网页。关闭后，先逐页返回。登录、认证、缴费和课表同步页面始终直接关闭。",
        Modifier.padding(16.dp), style = Type.footnote, color = colors.secondaryText)
}

@Composable
internal fun PreferenceSwitch(name: String, checked: Boolean, change: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    GroupRow(Modifier.pressFeedback(source, name).toggleable(checked, source, null, role = Role.Switch,
        onValueChange = change)) {
        Text(name, Modifier.weight(1f))
        val start by animateDpAsState(if (checked) 22.dp else 2.dp, motion(), label = name)
        Box(Modifier.size(51.dp, 31.dp).background(if (checked) colors.primary else colors.outline, CircleShape),
            contentAlignment = Alignment.CenterStart) {
            Spacer(Modifier.offset(x = start).size(27.dp).shadow(2.dp, CircleShape).background(Color.White))
        }
    }
}

@Composable
internal fun CacheSettings(power: PowerStore, hasTable: Boolean, clearPower: () -> Unit, removeTable: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var webBytes by remember { mutableStateOf<Long?>(null) }
    var tableBytes by remember { mutableStateOf<Long?>(null) }
    val powerBytes = remember(power.reading) { power.reading?.estimatedBytes() ?: 0L }
    LaunchedEffect(revision, hasTable) {
        tableBytes = withContext(Dispatchers.IO) { java.io.File(context.filesDir, "timetable.json").length() }
        // Chromium removes disk entries asynchronously. Recount instead of assuming zero.
        repeat(if (revision == 0) 1 else 3) { pass ->
            if (pass > 0) delay(650L * pass)
            webBytes = withContext(Dispatchers.IO) { webCacheBytes(context.cacheDir, context.dataDir) }
        }
    }
    Group("分类清理") {
        for (name in listOf("网页缓存", "电费余额", "课表")) {
            if (name != "网页缓存") Hairline(16)
            val bytes = when (name) {
                "网页缓存" -> webBytes
                "电费余额" -> powerBytes
                else -> tableBytes
            }
            GroupRow {
                Text(name, Modifier.weight(1f))
                val estimate = if (name == "电费余额" && powerBytes > 0L) "约 " else ""
                Text(bytes?.let { estimate + displayBytes(it) } ?: "计算中…",
                    color = colors.secondaryText, style = Type.subhead)
                if (name == "网页缓存" || (bytes ?: 0L) > 0L || (name == "课表" && hasTable))
                    TextAction("清除", onClick = { pending = name })
                else Spacer(Modifier.width(44.dp))
            }
        }
    }
    pending?.let { name ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("清除$name？") },
            text = { Text(when (name) {
                "电费余额" -> "删除上次电量、金额和房间记录，保留缴费配置。"
                "课表" -> "删除本机课表并取消后续提醒，保留导入源文件。"
                else -> "仅清除缓存的网页资源，保留登录状态和本机数据。"
            }) },
            confirmButton = { TextAction("清除") {
                when (name) {
                    "电费余额" -> clearPower()
                    "课表" -> removeTable()
                    else -> {
                        android.webkit.WebView(context).apply { clearCache(true); destroy() }
                        webBytes = null
                    }
                }
                revision++
                pending = null
            } },
            dismissButton = { TextAction("取消") { pending = null } })
    }
}

@Composable
internal fun SettingRow(name: String, note: String = "", action: () -> Unit) {
    GroupRow(Modifier.action(name, action)) {
        Text(name, Modifier.weight(1f))
        if (note.isNotEmpty()) Text(note, style = Type.footnote, color = colors.secondaryText)
        Chevron()
    }
}

@Composable
internal fun Settings(signedIn: Boolean, navigate: (String) -> Unit, login: () -> Unit,
    logout: (Boolean) -> Unit, open: (String, String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var dialog by remember { mutableStateOf("") }
    Group("偏好设置") {
        SettingRow("通知设置") { navigate("通知设置") }
        Hairline(16)
        SettingRow("文件管理") { navigate("文件管理") }
        Hairline(16)
        SettingRow("通用设置") { navigate("通用设置") }
        Hairline(16)
        SettingRow("清除缓存") { navigate("清除缓存") }
    }
    Group("支持") {
        SettingRow("意见反馈", "GitHub Issues") { navigate("意见反馈") }
        Hairline(16)
        SettingRow("版本更新", "v" + BuildConfig.VERSION_NAME) { navigate("版本更新") }
        Hairline(16)
        SettingRow("关于我们") { navigate("关于我们") }
    }
    Group("账号") {
        if (signedIn) {
            SettingRow("设备管理", "当前设备") { dialog = "设备管理" }
            Hairline(16)
            SettingRow("修改密码") {
                open("修改密码", accountPage("password"))
            }
            Hairline(16)
            SettingRow("修改手机号", "统一身份认证") { open("修改手机号", accountPage("userinfo")) }
            Hairline(16)
            SettingRow("重新验证校园账号", action = login)
            Hairline(16)
            SettingRow("切换账号") { dialog = "切换账号" }
        } else SettingRow("登录", action = login)
    }
    if (signedIn) {
        Spacer(Modifier.height(20.dp))
        Group {
            Box(Modifier.fillMaxWidth().action("退出登录") { dialog = "退出登录" }.padding(vertical = 14.dp),
                Alignment.Center) {
                Text("退出登录", color = if (colors.background == Color.Black) Color(0xFFFF6961) else Color(0xFFBF201B))
            }
        }
    }
    if (dialog.isNotBlank()) {
        val action = dialog
        val exiting = action == "退出登录" || action == "切换账号"
        AlertDialog(onDismissRequest = { dialog = "" }, title = { Text(action) },
            text = { Text(when (action) {
                "设备管理" -> android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE +
                    "\n可在本机退出当前校园账号。"
                "切换账号", "退出登录" -> "将退出本机登录并清除本机课表、缴费链接、电量、收藏和访问记录。不会删除导入的源文件。"
                else -> "请在系统设置中打开此应用的通知设置。"
            }) },
            confirmButton = { TextAction(if (exiting) action else "确定") {
                dialog = ""
                if (exiting) logout(action == "切换账号")
            } },
            dismissButton = { if (exiting) TextAction("取消") { dialog = "" } })
    }
}

@Composable
internal fun FileSettings(power: PowerStore, hasTable: Boolean, removeTable: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Group("本机文件") {
        GroupRow {
            Text("课表", Modifier.weight(1f))
            if (hasTable) TextAction("删除本机副本") { confirm = true }
            else Text("未导入", style = Type.footnote, color = colors.secondaryText)
        }
        Hairline(16)
        GroupRow {
            Text("缴费配置文件", Modifier.weight(1f))
            if (power.config != null) TextAction("解除关联", onClick = power::forgetConfig)
            else Text("未关联", style = Type.footnote, color = colors.secondaryText)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("删除本机课表？") },
        text = { Text("不会删除导入的源文件，可在智慧教学中重新同步。") },
        confirmButton = { TextAction("删除") { confirm = false; removeTable() } },
        dismissButton = { TextAction("取消") { confirm = false } })
}

@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Spacer(Modifier.fillMaxWidth().height(32.dp).background(colors.background, RoundedCornerShape(7.dp)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp).selectableGroup()) {
            options.forEach { mode ->
                val active = mode == selected
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).pressFeedback(source, label(mode))
                        .selectable(active, source, null, role = Role.RadioButton) { onSelect(mode) },
                    contentAlignment = Alignment.Center
                ) {
                    if (active) {
                        val shape = RoundedCornerShape(6.dp)
                        Spacer(Modifier.fillMaxWidth().height(28.dp).shadow(2.dp, shape)
                            .background(colors.surfaceContainerHigh))
                    }
                    Text(label(mode), style = Type.subhead)
                }
            }
        }
    }
}
