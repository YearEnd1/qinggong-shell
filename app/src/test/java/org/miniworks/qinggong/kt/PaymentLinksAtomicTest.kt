package org.miniworks.qinggong.kt

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class PaymentLinksAtomicTest {
    private val owner = ownerId("demo-user")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun fixture(card: Boolean) = "https://hub.17wanxiao.com/bsacs/light.action?flag=" +
        (if (card) "iqinggongda_ecardh5" else "iqinggongda_jiaofei") + "&ecardFunc=index&username=fixture"
    private val empty = JsonObject(emptyMap())
    private val pair = linkedMapOf(true to fixture(true), false to fixture(false))

    @Test fun secondFailureCannotReplaceFirst() {
        var stored = empty
        try {
            stored = prepareLinks(stored, pair, owner) { card, raw ->
                if (!card) throw java.io.IOException("test")
                sealLink(key, owner, card, raw)
            }
            fail()
        } catch (_: java.io.IOException) { assertEquals(empty, stored) }
    }

    @Test fun restoreAndRemoveOnlyOne() {
        val saved = prepareLinks(empty, pair, owner) { card, raw -> sealLink(key, owner, card, raw) }
        val restored = parseResponse(saved.toString())!!
        val card = restored.getValue("card").jsonObject.getValue("ciphertext").jsonPrimitive.content
        assertEquals(fixture(true), openLink(key, owner, true, card))
        assertFalse(saved.toString().contains("fixture"))
        for ((id, service) in listOf(ownerId("other") to true, owner to false)) {
            try { openLink(key, id, service, card); fail() }
            catch (_: javax.crypto.AEADBadTagException) { /* wrong account or service */ }
        }
        val after = prepareLinks(restored, mapOf(true to null), owner) { _, _ -> error("unexpected") }
        assertEquals(setOf("electricity"), after.keys)
        assertEquals(restored["electricity"], after["electricity"])
    }

    @Test fun automaticPairMustBeUnambiguousAndComplete() {
        val card = Service("校园卡", fixture(true))
        val power = Service("宿舍购电", fixture(false))
        assertNull(schoolPair(listOf(card)))
        assertNull(schoolPair(listOf(card, power, card.copy(url = card.url + "2"))))
        assertEquals(power.url, schoolPair(listOf(card, power))?.electricity)
        assertNull(schoolEntry(listOf(card.url), true))
    }

    @Test fun manualOverridesSchoolAndCorruptionFailsClosed() = kotlinx.coroutines.runBlocking {
        val auto = SchoolEntries.Pair("first", "second")
        assertEquals("manual", resolveEntry(true, setOf(true), { "manual" }, { error("unused") }, auto))
        assertNull(resolveEntry(true, setOf(true), { null }, null, auto))
        assertNull(resolveEntry(true, emptySet(), { null }, { emptyMap() }, auto))
        assertEquals("fromFile", resolveEntry(false, emptySet(), { null }, { mapOf(false to "fromFile") }, auto))
        assertEquals("first", resolveEntry(true, emptySet(), { null }, { mapOf(false to "fromFile") }, auto))
        assertNull(resolveEntry(false, emptySet(), { null }, null, SchoolEntries.Manual))
    }

    @Test fun webOriginsAreScoped() {
        fun accepts(url: String) = permittedFrame(url, false, false, false)
        assertTrue(accepts(CAS))
        for (raw in listOf("file:///x","content://demo/x","intent://demo","javascript:void(0)",
            "http://portal.zzuli.edu.cn","https://portal.zzuli.edu.cn.example/", "https://user@portal.zzuli.edu.cn/",
            "https://portal.zzuli.edu.cn:444/","https://zzzh.net.cn/")) assertFalse(accepts(raw))
        assertTrue(permittedFrame("https://zzzh.net.cn/", false, true, false))
        assertFalse(permittedFrame("https://www.zzuli.edu.cn/", true, false, false))
    }
}
