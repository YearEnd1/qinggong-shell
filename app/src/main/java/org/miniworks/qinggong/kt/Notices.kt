package org.miniworks.qinggong.kt

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private const val CHANNEL = "campus_messages"
private const val NOTICE = 85
private fun Context.noticePrefs() = getSharedPreferences("settings", 0)
private fun Context.manager() = getSystemService(NotificationManager::class.java)

internal fun forgetMessageNotice(context: Context) {
    context.noticePrefs().edit().remove("lastMessage").apply()
    context.manager().cancel(NOTICE)
}

@Composable
internal fun NotificationSetting() {
    val context = LocalContext.current
    val prefs = context.noticePrefs()
    var enabled by remember { mutableStateOf(prefs.getBoolean("notices", false) && context.manager().areNotificationsEnabled()) }
    fun change(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("notices", value).apply()
        if (!value) forgetMessageNotice(context)
        else android.widget.Toast.makeText(context, "打开或返回应用时检查新消息", android.widget.Toast.LENGTH_SHORT).show()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { change(it) }
    PreferenceSwitch("新消息通知", enabled) {
        if (it && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else if (it && !context.manager().areNotificationsEnabled()) {
            val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            runCatching { context.startActivity(intent) }
        } else change(it)
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun MessageNotices(portal: Portal, signedIn: Boolean, generation: Int, revision: Int) {
    if (!signedIn) return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var resumes by remember { mutableIntStateOf(0) }
    var lastRevision by remember(generation) { mutableIntStateOf(revision) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumes++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(generation, resumes, revision) {
        val reading = revision != lastRevision
        lastRevision = revision
        val prefs = context.noticePrefs()
        if (!prefs.getBoolean("notices", false) || !context.manager().areNotificationsEnabled()) return@LaunchedEffect
        val inbox = MessageRepository(portal).messages(false) ?: return@LaunchedEffect
        if (!prefs.getBoolean("notices", false)) return@LaunchedEffect
        val id = inbox.rows.firstOrNull()?.detail?.code
        if (id == null) { forgetMessageNotice(context); return@LaunchedEffect }
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val changed = hash != prefs.getString("lastMessage", null)
        prefs.edit().putString("lastMessage", hash).apply()
        if (!changed) return@LaunchedEffect
        if (reading) { context.manager().cancel(NOTICE); return@LaunchedEffect }
        val manager = context.manager()
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "系统消息", NotificationManager.IMPORTANCE_DEFAULT))
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        val launch = android.app.PendingIntent.getActivity(context, NOTICE,
            android.content.Intent(context, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = Notification.Builder(context, CHANNEL).setContentIntent(launch)
            .setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("轻·zzuli")
            .setContentText("有未读系统消息，请前往个人中心查看").setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
        manager.notify(NOTICE, notice)
    }
}
