package com.codesphere.sdk

import android.app.Activity
import android.content.Intent
import com.codesphere.sdk.internal.DeepLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinksTest {
    private val logged = mutableListOf<String>()
    private val logger = CodesphereLogger { _, message, _ -> logged += message }

    private class RecordingActivity : Activity() {
        val started = mutableListOf<Intent>()
        override fun startActivity(intent: Intent) {
            started += intent
        }
    }

    @Test
    fun `schemes outside the allowlist are never opened`() {
        val activity = RecordingActivity()
        val links = DeepLinks(setOf("islamicpdf"), openWebInBrowser = true, custom = null, logger = logger)
        listOf("javascript:alert(1)", "intent://x#Intent;component=com.app/.Secret;end", "file:///data/x", "content://a/b", "otherapp://x").forEach {
            assertFalse(it, links.open(activity, it))
        }
        assertTrue(activity.started.isEmpty())
        assertEquals(5, logged.count { "not allowed" in it })
        assertTrue(links.isAllowed("islamicpdf"))
        assertTrue(links.isAllowed("https"))
        assertFalse(links.isAllowed("market"))
    }

    @Test
    fun `web links open in the browser only when the app allows it`() {
        val activity = RecordingActivity()
        assertFalse(DeepLinks(emptySet(), openWebInBrowser = false, custom = null, logger = logger).open(activity, "https://example.com/a"))
        assertTrue(activity.started.isEmpty())
        assertTrue(DeepLinks(emptySet(), openWebInBrowser = true, custom = null, logger = logger).open(activity, "https://example.com/a"))
        assertEquals(1, activity.started.size)
    }

    @Test
    fun `the app's own handler sees the link first`() {
        val activity = RecordingActivity()
        val seen = mutableListOf<String>()
        val links = DeepLinks(emptySet(), openWebInBrowser = false, custom = { _, link -> seen += link; link.startsWith("/") }, logger = logger)
        assertTrue(links.open(activity, " /library/42 "))
        assertFalse(links.open(activity, "javascript:x"))
        assertEquals(listOf("/library/42", "javascript:x"), seen)
        assertTrue(activity.started.isEmpty())
    }

    @Test
    fun `scheme parsing needs no Android classes`() {
        assertEquals("islamicpdf", DeepLinks.schemeOf(" IslamicPDF://book/1"))
        assertEquals("https", DeepLinks.schemeOf("https://x"))
        assertNull(DeepLinks.schemeOf("/library/42"))
        assertNull(DeepLinks.schemeOf("1abc://x"))
    }
}
