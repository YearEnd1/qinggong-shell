package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class MessageTest {
    @Test fun masksAccount() {
        assertEquals("ABCD****IJKL", maskAccount("ABCDEFGHIJKL"))
        assertEquals("****", maskAccount("ABC"))
    }

    @Test fun formatsTime() {
        assertEquals("11-22 08:11", messageTime("2026-11-22T08:11:42", 2026))
        assertEquals("2025-12-31 23:59", messageTime("2025-12-31 23:59:58", 2026))
        assertEquals("--", messageTime("2025-02-29T12:00:00"))
    }

    @Test fun emptyInbox() {
        assertEquals(Inbox(emptyList(), 0), parseMessages("""{"code":200,"obj":null}"""))
        assertNull(parseMessages("""{"code":530,"obj":null}"""))
    }
}
