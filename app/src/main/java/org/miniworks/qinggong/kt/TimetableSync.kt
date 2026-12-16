package org.miniworks.qinggong.kt

import android.webkit.WebView
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.IOException
import kotlin.coroutines.resume

internal val timetableTarget = WebTarget("同步个人课表", TEACHING_ENTRY)

internal fun isSchedulePage(url: String?) =
    url?.startsWith("https://jwh5.zzuli.edu.cn/kingoh5/xiqueer/") == true

// The browser returns a JSON object, not a quoted string. Keep only fields used by
// the offline timetable, even if a newer version of the page adds more data.
internal fun schedulePayload(raw: String, now: Long): String? {
    if (raw.length > MAX_TABLE_BYTES) return null
    val root = parseResponse(raw) ?: return null
    fun JsonObject.fields(keys: List<String>) = filter { (key, value) ->
        key in keys && value is JsonPrimitive && value !== JsonNull
    }
    val keep = listOf("kcdm", "kcmc", "rkjs", "skdd", "xq", "jcdm", "jcxx", "skzs", "dsz", "beginTime")
    val data = root.fields(listOf("xn", "xq", "zc", "maxzc", "maxjc", "qssj", "jssj")).toMutableMap()
    for (day in 1..7) {
        val key = "week$day"
        val rows = root[key] as? JsonArray ?: return null
        data[key] = JsonArray(rows.map { row ->
            JsonObject((row as? JsonObject ?: return null).fields(keep))
        })
    }
    (root["sections"] as? JsonArray)?.let { sections ->
        data["sections"] = JsonArray(sections.filterIsInstance<JsonObject>().map {
            JsonObject(it.fields(listOf("jc", "time")))
        })
    }
    data["syncedAt"] = JsonPrimitive(now)
    return JsonObject(data).toString()
}

private suspend fun WebView.scheduleResult(script: String): String? =
    suspendCancellableCoroutine { pending ->
        evaluateJavascript(script) { result ->
            if (pending.isActive) pending.resume(result?.takeIf { isSchedulePage(url) })
        }
    }

// Only send the full adapter once per document. If the page is replaced, attach again.
private const val READ_RESULT = """
    location.origin === 'https://jwh5.zzuli.edu.cn' &&
    location.pathname.startsWith('/kingoh5/xiqueer/') &&
    window.__campusTimetableHook && (window.__campusTimetableHook.result || true)
"""

private suspend fun readSchedule(view: WebView, script: String): String? = withTimeoutOrNull(90_000L) {
    var attached = false
    var payload: String? = null
    while (payload == null) {
        delay(if (attached) 600 else 450)
        if (!isSchedulePage(view.url)) {
            attached = false
            continue
        }
        val result = view.scheduleResult(if (attached) READ_RESULT else script)
        attached = result == "true"
        if (result?.startsWith("{") == true) payload = result
    }
    payload
}

internal suspend fun syncSchedule(view: WebView, onFailure: () -> Unit, onResult: (Timetable) -> Unit) {
    val context = view.context.applicationContext
    val table = try {
        val script = withContext(Dispatchers.IO) {
            context.assets.open("timetable.js").bufferedReader().use { it.readText() }
        }
        val payload = readSchedule(view, script)
        if (payload == null || !isSchedulePage(view.url)) null else withContext(Dispatchers.IO) {
            val raw = schedulePayload(payload, System.currentTimeMillis()) ?: return@withContext null
            importTimetable(context.filesDir, raw.byteInputStream()) { ensureActive() }
        }
    } catch (_: IOException) {
        null
    }
    if (BuildConfig.DEBUG) Log.i(TAG, "sync items=${table?.days?.sumOf { it.size } ?: 0}")
    if (table == null) onFailure() else onResult(table)
}
