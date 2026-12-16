package com.codesphere.sdk

import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.LaunchDecoder
import com.codesphere.sdk.internal.SdkFlags
import com.codesphere.sdk.internal.SemVer
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KillSwitchTest {
    private fun decode(json: String) = LaunchDecoder(CodesphereLogger.Silent).decode(CodesphereJson.parseToJsonElement(json).jsonObject)

    private fun older(a: String, b: String) = SemVer.parse(a)!! < SemVer.parse(b)!!

    @Test
    fun `versions compare by number, and a pre-release comes before its release`() {
        assertTrue(older("0.2.0", "0.10.0"))
        assertTrue(older("0.2.0", "0.2.1"))
        assertTrue(older("0.2.0-beta.1", "0.2.0"))
        assertTrue(older("1", "1.0.1"))
        assertFalse(older("0.2.0", "0.2"))
        assertFalse(older("v1.2.3+build.9", "1.2.3"))
        assertNull(SemVer.parse("latest"))
        assertNull(SemVer.parse(""))
    }

    @Test
    fun `a missing or unreadable sdk block allows everything`() {
        assertEquals(SdkFlags.Default, decode("""{}""").sdk)
        assertEquals(SdkFlags.Default, decode("""{"config":{"sdk":"off"}}""").sdk)
        assertEquals(SdkFlags.Default, decode("""{"config":{"sdk":{"min_version":null,"push":"no","analytics":1}}}""").sdk)
        val features = SdkFlags(minVersion = "not-a-version").features("0.2.0")
        assertFalse(features.outdated)
        assertTrue(features.push && features.analytics && features.promotions)
    }

    @Test
    fun `each feature can be turned off on its own`() {
        val features = decode("""{"config":{"sdk":{"push":false,"analytics":true,"promotions":false}}}""").sdk.features("0.2.0")
        assertFalse(features.outdated)
        assertFalse(features.push)
        assertTrue(features.analytics)
        assertFalse(features.promotions)
    }

    @Test
    fun `below min_version only launch, update and the api stay on`() {
        val flags = decode("""{"config":{"sdk":{"min_version":"0.3.0"}}}""").sdk
        val old = flags.features("0.2.0")
        assertTrue(old.outdated)
        assertFalse(old.push || old.analytics || old.promotions)
        val current = flags.features("0.3.0")
        assertFalse(current.outdated)
        assertTrue(current.push && current.analytics && current.promotions)
    }

    @Test
    fun `flags persist with the cached payload`() {
        val raw = """{"config":{"sdk":{"min_version":"9.0.0","push":false}}}"""
        val cached = decode(CodesphereJson.parseToJsonElement(raw).jsonObject.toString())
        assertEquals("9.0.0", cached.sdk.minVersion)
        assertFalse(cached.sdk.push)
    }
}
