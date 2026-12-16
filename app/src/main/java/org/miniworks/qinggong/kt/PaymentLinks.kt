package org.miniworks.qinggong.kt

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun field(card: Boolean) = if (card) "card" else "electricity"

// This only controls page styling. Authentication and checkout keep their own layout.
internal fun usesPaymentLayout(service: String, raw: String): Boolean {
    val url = raw.toHttpUrlOrNull() ?: return false
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return false
    return when (service) {
        "上网缴费" -> url.host == "zzzh.net.cn" &&
            url.encodedPath.removeSuffix("/") == "/index/pay/index"
        "校园卡" -> url.host == "ecardh5.17wanxiao.com"
        else -> false
    }
}

internal fun powerEntry(json: String, card: Boolean = false): String? {
    return paymentEntries(json)[card]
}

internal fun paymentEntries(json: String): Map<Boolean, String> {
    val entries = parseResponse(json.removePrefix("\uFEFF")) ?: return emptyMap()
    return buildMap {
        for (card in listOf(false, true)) {
            val raw = (entries[field(card)] as? JsonPrimitive)?.contentOrNull ?: continue
            paymentLink(raw, card)?.let { put(card, it) }
        }
    }
}

internal fun paymentLink(input: String, card: Boolean): String? {
    val raw = input.trim()
    if (!safeHttps(raw) || raw.length > 4096 || raw.any(Char::isWhitespace) || !trustedNavigation(raw, true)) return null
    val url = raw.toHttpUrlOrNull() ?: return null
    val flag = if (card) "iqinggongda_ecardh5" else "iqinggongda_jiaofei"
    if (url.host != "hub.17wanxiao.com" || url.encodedPath != "/bsacs/light.action" ||
        url.fragment != null || url.querySize != 3 || url.queryParameter("flag") != flag ||
        url.queryParameter("ecardFunc") != "index") return null
    val account = url.queryParameter("username") ?: return null
    if (account.isBlank() || account.contains("memberAesEncrypt", true) ||
        account.any { it.isISOControl() || it in "{}&?#\\" }) return null
    return raw
}

internal fun linkAad(owner: String, card: Boolean) =
    "2|$owner|${field(card)}|manual".encodeToByteArray()

internal fun sealLink(key: SecretKey, owner: String, card: Boolean, raw: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    cipher.updateAAD(linkAad(owner, card))
    return java.util.Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(raw.encodeToByteArray()))
}

internal fun openLink(key: SecretKey, owner: String, card: Boolean, value: String): String {
    val bytes = java.util.Base64.getDecoder().decode(value)
    require(bytes.size in 29..20000)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
    cipher.updateAAD(linkAad(owner, card))
    return requireNotNull(paymentLink(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString(), card))
}

// Stage every changed entry before starting the single atomic file transaction.
internal fun prepareLinks(previous: JsonObject, changes: Map<Boolean, String?>, owner: String,
    seal: (Boolean, String) -> String): JsonObject {
    require(changes.isNotEmpty())
    val next = previous.toMutableMap()
    for ((card, raw) in changes) {
        if (raw == null) next.remove(field(card))
        else {
            val encrypted = seal(card, requireNotNull(paymentLink(raw, card)))
            next[field(card)] = buildJsonObject {
                put("version", 2)
                put("source", "manual")
                put("owner", owner)
                put("updatedAt", System.currentTimeMillis())
                put("ciphertext", encrypted)
            }
        }
    }
    return JsonObject(next)
}

internal class PaymentLinks(context: Context, private val access: Grant) {
    private val file = android.util.AtomicFile(java.io.File(context.filesDir, "entries-${access.owner}"))
    private val alias = "qinggong.manual.v2.${access.owner}"
    private companion object { val mutex = kotlinx.coroutines.sync.Mutex() }

    private fun key(create: Boolean): SecretKey? {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return generator.generateKey()
    }

    private fun snapshot(): JsonObject = try {
        requireNotNull(parseResponse(file.readFully().decodeToString()))
    } catch (_: java.io.FileNotFoundException) { JsonObject(emptyMap()) }

    private suspend fun <T> transaction(failed: T, work: (kotlin.coroutines.CoroutineContext) -> T) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureActive()
                if (!access.valid()) return@withLock failed
                try { work(coroutineContext) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { failed }
            }
        }

    suspend fun fields(): Set<Boolean>? = transaction<Set<Boolean>?>(null) {
        val doc = snapshot()
        setOf(true, false).filterTo(mutableSetOf()) { field(it) in doc }
    }

    suspend fun saveAll(changes: Map<Boolean, String?>): Boolean = transaction(false) { ctx ->
        val next = prepareLinks(snapshot(), changes, access.owner) { card, value ->
            sealLink(requireNotNull(key(true)), access.owner, card, value)
        }
        val stream = file.startWrite()
        try {
            stream.write(next.toString().encodeToByteArray())
            ctx.ensureActive()
            check(access.commit {
                ctx.ensureActive()
                file.finishWrite(stream)
            })
            true
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    suspend fun read(card: Boolean): String? = transaction<String?>(null) {
        val record = snapshot()[field(card)] as? JsonObject ?: return@transaction null
        require(record["version"] == JsonPrimitive(2) && record["owner"] == JsonPrimitive(access.owner) &&
            record["source"] == JsonPrimitive("manual"))
        openLink(requireNotNull(key(false)), access.owner, card, record.getValue("ciphertext").jsonPrimitive.content)
    }

    suspend fun erase() = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.delete()
            try {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
            } catch (_: java.security.GeneralSecurityException) {
                // The encrypted file was already removed.
            } catch (_: java.io.IOException) { /* Keystore unavailable. */ }
        }
    }
}
