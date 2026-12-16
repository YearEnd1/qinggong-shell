package org.miniworks.qinggong.kt

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.*
import java.time.temporal.ChronoUnit

internal data class LessonAlert(val at: LocalDateTime, val start: LocalDateTime, val names: List<String>)

internal fun nextAlert(table: Timetable?, now: LocalDateTime, lead: Int, merge: Boolean): LessonAlert? {
    if (table == null || table.sample || lead !in 0..180) return null
    for (offset in 0L..14L) {
        val date = now.toLocalDate().plusDays(offset)
        val courses = table.courseOn(table.currentWeek(date), date.dayOfWeek.value)
        val blocks = courseBlocks(courses)
        var index = 0
        while (index < blocks.size) {
            val first = blocks[index++]
            val period = first.periods.first
            val time = first.courses.firstNotNullOfOrNull { c -> c.begin?.takeIf { period == c.periods.first() } }
                ?: table.time(period)?.substringBefore('-')?.let { LocalTime.parse(it) } ?: continue
            val start = date.atTime(time)
            val names = first.courses.mapTo(linkedSetOf()) { it.name }
            var end = first.periods.last
            while (merge && index < blocks.size && blocks[index].periods.first == end + 1) {
                val last = table.time(end)?.substringAfter('-')?.let { LocalTime.parse(it) } ?: break
                val next = table.time(end + 1)?.substringBefore('-')?.let { LocalTime.parse(it) } ?: break
                if (ChronoUnit.MINUTES.between(last, next) !in 0..20) break
                val block = blocks[index++]
                names.addAll(block.courses.map { it.name })
                end = block.periods.last
            }
            val alarm = start.minusMinutes(lead.toLong())
            if (alarm > now) return LessonAlert(alarm, start, names.toList())
        }
    }
    return null
}

private const val LESSON = "org.miniworks.qinggong.kt.LESSON"
private const val CHANNEL = "course_reminders"
private const val ID = 86
private val zone = ZoneId.of("Asia/Shanghai")
private fun Context.preferences() = getSharedPreferences("settings", 0)
private fun Context.alarm(time: Long) = PendingIntent.getBroadcast(this, ID,
    Intent(this, LessonReceiver::class.java).setAction(LESSON).putExtra("at", time),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

internal fun Context.scheduleLesson(table: Timetable?) {
    val prefs = preferences()
    val alarms = getSystemService(AlarmManager::class.java)
    alarms.cancel(alarm(0))
    if (table == null || table.sample || !prefs.getBoolean("lessons", false)) {
        getSystemService(NotificationManager::class.java).cancel(ID)
        return
    }
    val now = LocalDateTime.now(zone)
    val next = nextAlert(table, now, prefs.getInt("lead", 15), prefs.getBoolean("merge", true))
    if (next == null && table.currentWeek(now.toLocalDate()) >= table.maxWeek) return
    // Wake once on the next course, or re-check after an empty fortnight.
    val at = next?.at ?: now.plusDays(7)
    val millis = at.atZone(zone).toInstant().toEpochMilli()
    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, alarm(millis))
}

class LessonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.preferences()
        if (!prefs.getBoolean("lessons", false)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val table = loadTimetable(context.filesDir)
                if (!prefs.getBoolean("lessons", false)) return@launch
                context.scheduleLesson(table)
                if (intent.action != LESSON) return@launch
                val at = intent.getLongExtra("at", 0)
                if (System.currentTimeMillis() - at !in 0L..900000L) return@launch
                val trigger = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone)
                val event = nextAlert(table, trigger.minusSeconds(1), prefs.getInt("lead", 15),
                    prefs.getBoolean("merge", true)) ?: return@launch
                if (event.at != trigger || LocalDateTime.now(zone) > event.start.plusMinutes(5)) return@launch
                if (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    return@launch
                val manager = context.getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "课程通知", NotificationManager.IMPORTANCE_DEFAULT))
                val content = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
                manager.notify(ID, Notification.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(content)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
                    .setContentTitle("课程提醒 · " + event.start.toLocalTime().toString().take(5))
                    .setContentText(event.names.joinToString("、")).build())
            } finally { pending.finish() }
        }
    }
}

@Composable
internal fun NotificationSettings(table: Timetable?) {
    val context = LocalContext.current
    val prefs = remember { context.preferences() }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lessons", false)) }
    var merge by remember { mutableStateOf(prefs.getBoolean("merge", true)) }
    var lead by remember { mutableIntStateOf(prefs.getInt("lead", 15)) }
    var editing by remember { mutableStateOf(false) }
    fun change(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("lessons", value).apply()
        context.scheduleLesson(table)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { change(it) }
    Group("消息") { NotificationSetting() }
    Group("课表") {
        PreferenceSwitch("课程通知", enabled) {
            if (it && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else change(it)
        }
        Hairline(16)
        GroupRow(Modifier.action("提前时间") { editing = true }) {
            Text("提前时间", Modifier.weight(1f))
            Text(if (lead == 0) "上课时" else "$lead 分钟", color = colors.secondaryText)
            Chevron()
        }
        Hairline(16)
        PreferenceSwitch("合并连堂课", merge) {
            merge = it
            prefs.edit().putBoolean("merge", it).apply()
            context.scheduleLesson(table)
        }
    }
    Text(if (table == null || table.sample) "同步或导入课表后生效。"
        else "合并节次连续、间隔不超过 20 分钟的课程。按北京时间提醒，系统省电策略可能延迟通知。",
        Modifier.padding(16.dp), style = Type.footnote, color = colors.secondaryText)
    if (editing) {
        var text by remember { mutableStateOf(lead.toString()) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("提前时间") },
            text = { OutlinedTextField(text, { text = it.filter(Char::isDigit).take(3) }, singleLine = true,
                label = { Text("0 到 180 分钟") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(enabled = (text.toIntOrNull() ?: -1) in 0..180, onClick = {
                lead = text.toInt()
                prefs.edit().putInt("lead", lead).apply()
                context.scheduleLesson(table)
                editing = false
            }) { Text("保存") } }, dismissButton = { TextAction("取消") { editing = false } })
    }
}
