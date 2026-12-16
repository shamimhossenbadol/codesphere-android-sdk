package com.codesphere.sdk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreTargetsTest {
    @Test
    fun `no store url opens this app in the Play Store app, then on the web`() {
        val targets = storeTargets(null, "com.example.app")
        assertEquals(listOf("market://details?id=com.example.app", "https://play.google.com/store/apps/details?id=com.example.app"), targets.map { it.uri })
        assertEquals("com.android.vending", targets[0].packageName)
        assertNull(targets[1].packageName)
    }

    @Test
    fun `a Play link keeps its own package id`() {
        val targets = storeTargets("https://play.google.com/store/apps/details?id=com.other.app&hl=bn", "com.example.app")
        assertEquals("market://details?id=com.other.app", targets[0].uri)
        assertEquals("https://play.google.com/store/apps/details?id=com.other.app&hl=bn", targets[1].uri)
    }

    @Test
    fun `another store opens as a plain link and unsafe schemes are ignored`() {
        assertEquals(listOf("https://appgallery.example/app/1"), storeTargets("https://appgallery.example/app/1", "a.b").map { it.uri })
        assertEquals("market://details?id=a.b", storeTargets("javascript:alert(1)", "a.b")[0].uri)
    }
}
