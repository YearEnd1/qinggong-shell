package org.miniworks.qinggong.kt

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

const val TAG = "QinggongKT"

class Portal(private val cookies: CookieManager) {
    private companion object {
        val client = OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
        val images = client.newBuilder().followRedirects(false).callTimeout(6, TimeUnit.SECONDS).build()
    }

    internal fun sessionCookie() = cookiePair(cookies.getCookie(MESSAGES), "sid")
    internal fun hasCasTicket() = cookiePair(cookies.getCookie(CAS), "CASTGC") != null
    internal var expired: ((String) -> Unit)? = null
    internal suspend fun identity() = post("identity",
        "https://portal.zzuli.edu.cn/portal/sso/getSession?menu=false",
        FormBody.Builder().build(), { if (it == null) 0 else 1 }, ::validatedAccount)

    suspend fun check(): Session {
        val sid = cookiePair(cookies.getCookie(MESSAGES), "sid")
        if (sid == null) return Session.SignedOut
        val request = Request.Builder().url(MESSAGES)
            .post(FormBody.Builder().add("state", "0").build())
            .header("Cookie", sid).build()
        return fetch("session check", request, count = { it.second }) { code, body ->
            val result = if (code == 200) parseResponse(body) else null
            val status = sessionStatus(result)
            status to if (status == Session.SignedIn) (result?.get("obj") as? kotlinx.serialization.json.JsonArray).orEmpty().size else 0
        }?.first ?: Session.Unknown
    }

    internal suspend fun <T> post(
        label: String, url: String, form: FormBody,
        count: (T?) -> Int, parse: (String) -> T?
    ): T? {
        val sid = cookiePair(cookies.getCookie(url), "sid") ?: return null
        val request = Request.Builder().url(url).header("Cookie", sid).post(form).build()
        val notify = expired
        var invalid = false
        val result = fetch(label, request, count) { code, body ->
            invalid = code == 401 || (code == 200 &&
                parseResponse(body)?.get("code") == kotlinx.serialization.json.JsonPrimitive(530))
            if (code == 200 && !invalid) parse(body) else null
        }
        if (invalid) withContext(Dispatchers.Main.immediate) { notify?.invoke(sid) }
        return result
    }

    internal suspend fun news(): HomeNews? =
        fetch("news", Request.Builder().url(SCHOOL).build(), { it?.articles?.size ?: 0 }) { http, body ->
            if (http in 200..299) headlines(body).takeIf { it.isNotEmpty() }?.let {
                HomeNews(it, features(body))
            } else null
        }

    internal suspend fun thumbnail(feature: Feature): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(feature.image).build()
            images.newCall(request).execute().use { response ->
                val body = response.body ?: return@use null
                val limit = 512L * 1024
                if (!response.isSuccessful || body.contentLength() > limit ||
                    body.source().request(limit + 1)) return@use null
                val bytes = body.source().readByteArray()
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (opts.outWidth !in 1..8192 || opts.outHeight !in 1..8192) return@use null
                opts.inJustDecodeBounds = false
                opts.inSampleSize = 1
                while (maxOf(opts.outWidth, opts.outHeight) > 960 * opts.inSampleSize) opts.inSampleSize *= 2
                opts.inPreferredConfig = Bitmap.Config.RGB_565
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
        } catch (_: IOException) {
            null
        }
    }

    internal suspend fun <T> fetch(
        label: String, request: Request,
        count: (T) -> Int = { (it as? Collection<*>)?.size ?: 0 },
        parse: (Int, String) -> T
    ): T? = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        var code = 0
        var length = 0
        var items = 0
        try {
            client.newCall(request).execute().use { response ->
                code = response.code
                val bytes = response.body?.bytes() ?: return@use null
                length = bytes.size
                parse(code, bytes.decodeToString(throwOnInvalidSequence = true)).also { items = count(it) }
            }
        } catch (_: IOException) {
            null
        } finally {
            if (BuildConfig.DEBUG) Log.i(TAG, "$label code=$code items=$items ms=${SystemClock.elapsedRealtime() - start} len=$length")
        }
    }
}
