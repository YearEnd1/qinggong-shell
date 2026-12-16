package org.miniworks.qinggong.kt

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

private fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("轻·zzuli", text))
    Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show()
}

private fun Context.projectPage(path: String) {
    val url = PROJECT + path
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        return
    } catch (_: ActivityNotFoundException) {
        // Some emulators have no external browser.
    } catch (_: SecurityException) {
        // The device may restrict browser launches.
    }
    copyText(url)
    Toast.makeText(this, "无法打开浏览器，已复制链接", Toast.LENGTH_LONG).show()
}

@Composable
private fun AppIdentity() {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(78.dp).clip(RoundedCornerShape(18.dp))) {
            for (asset in listOf(R.drawable.campus_back, R.drawable.campus))
                Image(painterResource(asset), null, Modifier.fillMaxSize().scale(1.5f))
        }
        Spacer(Modifier.height(12.dp))
        Text("轻·zzuli", style = Type.title2)
        Text("公开版  " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")",
            style = Type.subhead, color = colors.secondaryText)
    }
}

@Composable
internal fun ProjectFeedback() {
    val context = LocalContext.current
    Group("GitHub Issues") {
        SettingRow("报告问题") { context.projectPage("/issues/new?template=bug.yml&version=" + BuildConfig.VERSION_NAME) }
        Hairline(16)
        SettingRow("功能建议") { context.projectPage("/issues/new?template=feature.yml") }
        Hairline(16)
        SettingRow("已有反馈") { context.projectPage("/issues") }
    }
    Text("反馈会公开显示。请先遮盖截图中的学号、手机号和房间号。请勿提交密码、验证码、二维码或缴费链接。",
        Modifier.padding(16.dp), style = Type.footnote, color = colors.secondaryText)
    Group {
        SettingRow("复制版本信息", "v" + BuildConfig.VERSION_NAME) {
            context.copyText("轻·zzuli 公开版 " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE +
                ") · Android " + android.os.Build.VERSION.RELEASE)
        }
    }
    Text("只复制应用版本和 Android 版本，是否粘贴由你决定。", Modifier.padding(16.dp),
        style = Type.footnote, color = colors.secondaryText)
}

@Composable
internal fun ProjectUpdate() {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(attempt) { mutableStateOf<Update>(Update.Loading) }
    LaunchedEffect(attempt) { result = checkRelease() }
    val status = result
    AppIdentity()
    Group {
        GroupRow {
            Text(status.label, Modifier.weight(1f), style = Type.headline)
            if (status == Update.Loading) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
        }
        if (status is Update.Available) {
            if (status.notes.isNotBlank()) {
                Hairline(16)
                Text(status.notes, Modifier.padding(16.dp), style = Type.subhead, color = colors.secondaryText)
            }
            Hairline(16)
            SettingRow("查看新版与下载") { context.projectPage("/releases/tag/" + status.tag) }
        } else if (status != Update.Loading) {
            Hairline(16)
            TextAction("重新检查", Modifier.fillMaxWidth()) { attempt++ }
        }
    }
    Spacer(Modifier.height(16.dp))
    Group { SettingRow("历史版本", "GitHub") { context.projectPage("/releases") } }
    Text("仅检查公开版的正式发布。下载和安装均需你确认。", Modifier.padding(16.dp),
        style = Type.footnote, color = colors.secondaryText)
}

@Composable
internal fun AboutSettings(navigate: (String) -> Unit) {
    val context = LocalContext.current
    AppIdentity()
    Group {
        SettingRow("版本更新") { navigate("版本更新") }
        Hairline(16)
        SettingRow("意见反馈") { navigate("意见反馈") }
        Hairline(16)
        SettingRow("项目主页", "GitHub") { context.projectPage("") }
        Hairline(16)
        SettingRow("开源许可", "GPL-3.0-only") { context.projectPage("/blob/main/LICENSE") }
    }
    Text("非官方校园客户端。登录和校园业务由学校与相应服务商处理。",
        Modifier.padding(16.dp), style = Type.footnote, color = colors.secondaryText)
}
