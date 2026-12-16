package org.miniworks.qinggong.kt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

const val CAS = "https://kys.zzuli.edu.cn/cas/login"
const val EXCHANGE = "https://portal.zzuli.edu.cn/portal/sso/login?url=https%3A%2F%2Fportal.zzuli.edu.cn%2F"
const val MESSAGES = "https://portal.zzuli.edu.cn/portal/pc/message/list"
const val SCHOOL = "https://www.zzuli.edu.cn/"

fun cookiePair(header: String?, name: String): String? =
    header?.split(';')?.map(String::trim)?.firstOrNull {
        it.startsWith("$name=") && it.length > name.length + 1
    }

enum class Session { SignedIn, SignedOut, Unknown }

// Mirrors app/src/lib.rs fetch_messages. An empty inbox is valid.
fun sessionStatus(http: Int, body: String): Session {
    if (http != 200) return Session.Unknown
    return sessionStatus(parseResponse(body))
}

internal fun parseResponse(body: String): JsonObject? = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

internal fun sessionStatus(result: JsonObject?): Session {
    if (result == null) return Session.Unknown
    val code = result["code"] as? JsonPrimitive ?: return Session.Unknown
    if (code.isString) return Session.Unknown
    return when (code.intOrNull) {
        530 -> Session.SignedOut
        200 -> when (val rows = result["obj"]) {
            null, JsonNull -> Session.SignedIn
            is JsonArray -> if (rows.all(::validRow)) Session.SignedIn else Session.Unknown
            else -> Session.Unknown
        }
        else -> Session.Unknown
    }
}

private fun validRow(row: JsonElement): Boolean {
    if (row !is JsonObject) return false
    return listOf("portalCommonMessageTitle", "memberNickname", "portalCommonMessageCreatTime")
        .all { (row[it] as? JsonPrimitive)?.isString == true } &&
        listOf("portalCommonMessageContent", "portalCommonMessageMobileUrl", "portalCommonMessagePcUrl")
            .all { row[it] == null || row[it] == JsonNull || (row[it] as? JsonPrimitive)?.isString == true }
}

data class Headline(val title: String, val date: String, val url: String)

private const val LIST = "<ul class=\"news_list\">"
private val datePattern = Regex("""(?:[0-9]{4}-)?[0-9]{2}-[0-9]{2}""")

// data/src/info.rs + ui/src/home.rs: skip multi-class lists and take three in page order.
fun headlines(html: String): List<Headline> = buildList {
    var offset = 0
    while (true) {
        val start = html.indexOf(LIST, offset)
        if (start < 0) break
        val end = html.indexOf("</ul>", start + LIST.length)
        if (end < 0) break
        for (row in html.substring(start, end).splitToSequence("<li").drop(1)) {
            if ("</li>" !in row) continue
            parseRow(row.substringBefore("</li>"))?.let { add(it) }
            if (size == 3) return@buildList
        }
        offset = end + 5
    }
}

internal fun String.attribute(name: String): String? {
    val value = if (startsWith("$name=")) substringAfter('=') else substringAfter(" $name=", "")
    val quote = value.firstOrNull() ?: return null
    if (quote != '\'' && quote != '"') return null
    val end = value.indexOf(quote, 1)
    return if (end >= 0) value.substring(1, end) else null
}

internal fun parseRow(row: String): Headline? {
    val date = row.splitToSequence('>').map { it.substringBefore('<', "").trim() }
        .firstOrNull(datePattern::matches).orEmpty().takeLast(5)
    for (anchor in row.splitToSequence("<a ").drop(1)) {
        val tag = " " + anchor.substringBefore('>')
        val text = anchor.substringAfter('>', "")
        if ("</a>" !in text) continue
        val href = tag.attribute("href") ?: continue
        val url = when {
            href.startsWith("/") && !href.startsWith("//") -> SCHOOL + href.drop(1)
            href.startsWith("https://") || href.startsWith("http://") -> href
            else -> continue
        }
        val title = (tag.attribute("title") ?: text.substringBefore("</a>")).trim()
        if (title.isNotEmpty() && '<' !in title) {
            return Headline(title.replace("&amp;", "&"), date, url)
        }
    }
    return null
}
