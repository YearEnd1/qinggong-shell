package org.miniworks.qinggong.kt

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SessionIsolationTest {
    @Test fun invalidBusinessResponseNeverEstablishesIdentity() {
        for (raw in listOf("<html>login</html>", "{}", """{"code":530,"obj":{"memberUsername":"demo"}}""",
            """{"code":"200","obj":{"memberUsername":"demo"}}""", """{"code":200,"obj":[]}""",
            """{"code":200,"obj":{"memberUsername":1}}""", """{"code":200,"obj":{"memberUsername":null}}""")) {
            assertNull(validatedAccount(raw))
        }
        fun parse(name: String) = validatedAccount("""{"code":200,"obj":{"memberUsername":"$name"}}""")
        for (invalid in listOf("", "  ", "x".repeat(129), "foo/bar", "null")) assertNull(parse(invalid))
        assertEquals("demo-user", parse("demo-user"))
        assertEquals("示例", parse("示例"))
    }

    @Test fun delayedDiscoveryAfterLogoutCannotPublish() = runBlocking {
        val gate = SessionGate()
        val epoch = gate.invalidate()
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val result = async {
            gate.authorize(epoch, { true }, { "demo" }) {
                started.complete(Unit)
                resume.await()
                SchoolEntries.Manual
            }
        }
        started.await()
        val newer = gate.invalidate()
        resume.complete(Unit)
        assertNull(result.await())
        assertNotNull(gate.authorize(newer, { true }, { "other" }) { SchoolEntries.Manual })
    }

    @Test fun differentIdentityOnReturnFailsClosed() = runBlocking {
        val gate = SessionGate()
        var identity = "demo"
        assertNull(gate.authorize(gate.invalidate(), { true }, { identity }) {
            identity = "other"
            SchoolEntries.Manual
        })
        assertNull(gate.authorize(gate.invalidate(), { false }, { "demo" }) { error("unexpected") })
        assertNull(gate.authorize(gate.invalidate(), { true }, { null }) { error("unexpected") })
    }

    @Test fun recreationAndExpiredCookiesRejectLateReadings() = runBlocking {
        val gate = SessionGate()
        var live = true
        val old = gate.authorize(gate.invalidate(), { live }, { "demo" }) { SchoolEntries.Manual }!!
        var written = false
        gate.invalidate()
        val newer = SessionGate()
        val fresh = newer.authorize(newer.invalidate(), { live }, { "demo" }) { SchoolEntries.Missing }!!
        assertNotEquals(fresh.epoch, old.epoch)
        assertFalse(old.commit { written = true })
        live = false
        assertFalse(fresh.commit { written = true })
        assertFalse(written)
    }

    @Test fun cancelledOrTimedOutVerificationDoesNotPublish() = runBlocking {
        val gate = SessionGate()
        val epoch = gate.invalidate()
        val blocked = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.authorize(epoch, { true }, { "demo" }) { awaitCancellation() }
            fail("cancel swallowed")
        }
        blocked.cancelAndJoin()
        assertTrue(blocked.isCancelled)
        assertNull(withTimeoutOrNull(50) {
            gate.authorize(epoch, { true }, { awaitCancellation() }) { error("unexpected") }
        })
    }
}
