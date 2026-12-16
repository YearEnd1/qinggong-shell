package org.miniworks.qinggong.kt

import java.io.File
import java.nio.file.Files
import java.util.Locale

internal fun displayBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var n = bytes.toDouble()
    var i = -1
    do {
        n /= 1024
        i++
    } while (n >= 1024 && i < units.lastIndex)
    return String.format(Locale.ROOT, "%.1f %s", n, units[i])
}

// Only count WebView's HTTP resource cache. Cookies, databases and the app's other caches survive clearCache().
internal fun webCacheBytes(cache: File, data: File): Long {
    val roots = listOf(File(cache, "WebView"), File(cache, "org.chromium.android_webview"),
        File(data, "app_webview/Default/Cache"), File(data, "app_webview/Cache"))
    return roots.sumOf { root ->
        root.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }
    }
}

// Estimate just the reading's preferences, without counting rate, file permission or encrypted links.
internal fun PowerReading.estimatedBytes(): Long {
    fun field(name: String, value: String?): Int {
        if (value == null) return 0
        val xml = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return "    <string name=\"$name\">$xml</string>\n".encodeToByteArray().size
    }
    return ("    <long name=\"at\" value=\"$time\" />\n" +
        "    <boolean name=\"manual\" value=\"$manual\" />\n").length.toLong() +
        field("kwh", kwh) + field("yuan", yuan) + field("room", room)
}
