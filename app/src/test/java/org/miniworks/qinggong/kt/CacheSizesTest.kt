package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CacheSizesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun fileSizesAreReadable() {
        assertEquals("0 B", displayBytes(0))
        assertEquals("1023 B", displayBytes(1023))
        assertEquals("1.0 KB", displayBytes(1024))
        assertEquals("1.5 MB", displayBytes(1572864))
        assertEquals("2.0 GB", displayBytes(2L shl 30))
    }

    @Test fun excludesAccountAndUnrelatedFiles() {
        val data = folder.root
        val cache = folder.newFolder("cache")
        assertEquals(0L, webCacheBytes(cache, data))
        cache.resolve("WebView/Default/HTTP Cache").apply { mkdirs() }.resolve("item").writeBytes(ByteArray(72))
        cache.resolve("other").writeBytes(ByteArray(81))
        val profile = folder.newFolder("app_webview", "Default")
        profile.resolve("Cookies").writeBytes(ByteArray(1024))
        profile.resolve("Cache").apply { mkdirs() }.resolve("block").writeBytes(ByteArray(15))
        assertEquals(87L, webCacheBytes(cache, data))
    }

    @Test fun readingEstimateCountsUtf8AndXmlEscapes() {
        val sample = PowerReading("3.1", null, 1L)
        val delta = sample.copy(room = "楼&").estimatedBytes() - sample.estimatedBytes()
        assertEquals(8L, delta)
    }
}
