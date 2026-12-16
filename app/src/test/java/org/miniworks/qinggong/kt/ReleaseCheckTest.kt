package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class ReleaseCheckTest {
    private fun response(tag: String) = """{"tag_name":"$tag","draft":false,"prerelease":false,
        "body":"Release notes","html_url":"https://other.example/test"}"""
    @Test fun comparesNumerically() {
        val status = releaseStatus("0.2.0", 200, response("v0.10.0")) as Update.Available
        assertEquals("v0.10.0", status.tag)
        assertEquals("Release notes", status.notes)
        assertEquals(Update.Current, releaseStatus("0.2.0", 200, response("0.2.0")))
        assertEquals(Update.Ahead, releaseStatus("1.0.0", 200, response("v0.99.99")))
    }
    @Test fun excludesUntrustedAndUnstableTags() {
        for (tag in listOf("v1.0.0-rc1", "../1.0.0", "v1.0.0/next", "00.1.3", "v1000000000.0.1"))
            assertEquals(Update.Invalid, releaseStatus("0.2.0", 200, response(tag)))
        for (field in listOf("draft", "prerelease"))
            assertEquals(Update.Invalid, releaseStatus("0.2.0", 200,
                response("v1.2.0").replace("\"$field\":false", "\"$field\":true")))
    }
    @Test fun distinguishesEmptyAndFailure() {
        assertEquals(Update.NoRelease, releaseStatus("0.2.0", 404, ""))
        assertEquals(Update.Busy, releaseStatus("0.2.0", 429, ""))
        assertEquals(Update.Failed, releaseStatus("0.2.0", 500, ""))
        assertEquals(Update.Invalid, releaseStatus("0.2.0", 200, "<html>"))
    }
}
