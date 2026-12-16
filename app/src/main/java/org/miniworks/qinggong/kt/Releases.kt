package org.miniworks.qinggong.kt

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request

internal const val PROJECT = "https://github.com/YearEnd1/qinggong-shell"
private const val LATEST = "https://api.github.com/repos/YearEnd1/qinggong-shell/releases/latest"
private val stableTag = Regex("""v?(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})""")

private fun version(text: String) = stableTag.matchEntire(text)?.groupValues?.drop(1)?.map { it.toInt() }

internal sealed class Update(val label: String) {
    object Loading : Update("正在检查更新…")
    object NoRelease : Update("暂未发布正式版本")
    object Current : Update("已是最新版本")
    object Ahead : Update("本机版本高于最新发布版")
    object Busy : Update("GitHub 暂时限制了请求，请稍后重试")
    object Failed : Update("检查失败，请检查网络或稍后重试")
    object Invalid : Update("无法识别发布信息，请前往 GitHub 查看")
    class Available(val tag: String, val notes: String) : Update("发现新版本 ${tag.removePrefix("v")}")
}

internal fun releaseStatus(current: String, code: Int, body: String): Update {
    when (code) {
        404 -> return Update.NoRelease
        403, 429 -> return Update.Busy
        200 -> Unit
        else -> return Update.Failed
    }
    val data = parseResponse(body) ?: return Update.Invalid
    if (data["draft"] != JsonPrimitive(false) || data["prerelease"] != JsonPrimitive(false)) return Update.Invalid
    val tag = (data["tag_name"] as? JsonPrimitive)?.contentOrNull ?: return Update.Invalid
    val next = version(tag) ?: return Update.Invalid
    val local = version(current) ?: return Update.Invalid
    val difference = next.indices.firstOrNull { next[it] != local[it] } ?: return Update.Current
    if (next[difference] < local[difference]) return Update.Ahead
    val notes = (data["body"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim().take(1500)
    return Update.Available(tag, notes)
}

private val releaseClient by lazy {
    OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
}

// No portal cookies, account identifiers, local files or GitHub credentials.
internal suspend fun checkRelease(): Update = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json")
        .header("User-Agent", "qinggong-shell/" + BuildConfig.VERSION_NAME).build()
    try {
        releaseClient.newCall(request).execute().use { response ->
            ensureActive()
            if (!response.isSuccessful) return@use releaseStatus(BuildConfig.VERSION_NAME, response.code, "")
            val body = response.body ?: return@use Update.Invalid
            if (body.source().request(1024L * 1024 + 1)) return@use Update.Invalid
            releaseStatus(BuildConfig.VERSION_NAME, response.code, body.string())
        }
    } catch (e: CancellationException) { throw e }
    catch (_: IOException) { Update.Failed }
}
