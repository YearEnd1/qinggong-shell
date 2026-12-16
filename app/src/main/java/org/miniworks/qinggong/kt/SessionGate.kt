package org.miniworks.qinggong.kt

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal sealed interface SchoolEntries {
    data object Manual : SchoolEntries
    data object Missing : SchoolEntries
    class Pair(val card: String, val electricity: String) : SchoolEntries
}

internal fun schoolPair(rows: List<Service>): SchoolEntries.Pair? {
    fun match(name: String, card: Boolean) = rows.asSequence().filter { it.name == name }
        .mapNotNull { paymentLink(it.url, card) }.distinct().singleOrNull()
    return SchoolEntries.Pair(match("校园卡", true) ?: return null, match("宿舍购电", false) ?: return null)
}

internal fun validatedAccount(body: String): String? {
    val response = parseResponse(body) ?: return null
    if (response["code"] != JsonPrimitive(200)) return null
    val field = (response["obj"] as? JsonObject)?.get("memberUsername") as? JsonPrimitive ?: return null
    return field.takeIf { it.isString }?.content?.takeIf { name ->
        name.length in 1..128 && !name.equals("null", true) &&
            name.all { it.isLetterOrDigit() || it in "._-@" }
    }
}

internal suspend fun resolveEntry(card: Boolean, saved: Set<Boolean>, local: suspend () -> String?,
    file: (suspend () -> Map<Boolean, String>)?, auto: SchoolEntries): String? {
    if (card in saved) return local()
    if (file != null) {
        val entries = file()
        if (entries.isEmpty()) return null
        entries[card]?.let { return it }
    }
    if (auto !is SchoolEntries.Pair) return null
    return if (card) auto.card else auto.electricity
}

// Store only a namespace, never an account or a cookie in preferences, logs or saved UI state.
internal fun ownerId(account: String): String = MessageDigest.getInstance("SHA-256")
    .digest(account.encodeToByteArray()).joinToString("") { "%02x".format(it) }

internal class Grant(val epoch: Long, val owner: String, val entries: SchoolEntries,
    private val lock: Any, private val current: () -> Boolean) {
    fun valid() = current()
    // Serialize final publication with logout and activity disposal.
    fun commit(action: () -> Unit): Boolean = synchronized(lock) {
        if (!valid()) return false
        action()
        true
    }
}

internal class SessionGate {
    private companion object { val next = AtomicLong() }
    @Volatile private var generation = 0L
    fun invalidate(): Long = synchronized(this) { next.incrementAndGet().also { generation = it } }
    fun current(epoch: Long) = epoch == generation

    // Called on the UI dispatcher. Only a verified identity can enter manual fallback.
    suspend fun authorize(epoch: Long, sameSession: () -> Boolean, identity: suspend () -> String?,
        discover: suspend () -> SchoolEntries): Grant? {
        fun live() = current(epoch) && sameSession()
        if (!live()) return null
        val start = identity() ?: return null
        currentCoroutineContext().ensureActive()
        if (!live()) return null
        val entries = withTimeoutOrNull(12_000) { discover() } ?: SchoolEntries.Missing
        currentCoroutineContext().ensureActive()
        if (!live() || identity() != start) return null
        currentCoroutineContext().ensureActive()
        if (!live()) return null
        return Grant(epoch, ownerId(start), entries, this, ::live)
    }
}
