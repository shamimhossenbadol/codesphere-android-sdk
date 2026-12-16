package com.codesphere.sdk

import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.LaunchDecoder
import com.codesphere.sdk.internal.UpdateStatus
import com.codesphere.sdk.launch.AuthMode
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LenientPayloadTest {
    private val warnings = mutableListOf<String>()
    private val decoder = LaunchDecoder { _, message, _ -> warnings += message }

    private fun decode(json: String) = decoder.decode(CodesphereJson.parseToJsonElement(json).jsonObject)

    @Test
    fun `a malformed promotion is dropped and the rest of the payload survives`() {
        val p = decode(
            """{"device":{"id":3},"promotion":{"id":"four","title":5},"notifications_unread":7,
               "config":{"update":{"status":"force","latest_version":12},"auth":{"mode":"required"}}}""",
        )
        assertNull(p.promotion)
        assertEquals(3L, p.device?.id)
        assertEquals(7, p.notificationsUnread)
        assertEquals(UpdateStatus.FORCE, p.update.status)
        assertEquals(AuthMode.REQUIRED, p.auth.mode)
        assertTrue(warnings.any { "promotion" in it })
    }

    @Test
    fun `a bad more apps item is skipped, good ones are kept`() {
        val p = decode(
            """{"more_apps":{"version":"v3","items":[{"id":1,"name":"A","package_name":"a.b"},{"name":"no id"},42,
               {"id":2,"name":"B","package_name":"c.d","installed":"maybe"}]}}""",
        )
        assertEquals(listOf("A"), p.moreApps.map { it.name })
        assertEquals("v3", p.moreAppsVersion)
    }

    @Test
    fun `a bad user, field list or counter falls back without failing the launch`() {
        val p = decode(
            """{"user":{"id":1},"notifications_unread":"many",
               "config":{"topics":["all",3,null],"auth":{"signup_fields":[{"key":"name","type":"text"},{"label":"no key"}],
               "session":42},"update":{"latest_version":"ten"}}}""",
        )
        assertNull(p.user)
        assertEquals(0, p.notificationsUnread)
        assertEquals(listOf("all"), p.topics)
        assertEquals(listOf("name"), p.auth.signupFields.map { it.key })
        assertNull(p.update.latestVersion)
    }

    @Test
    fun `nulls and wrong section types are treated as missing`() {
        val p = decode("""{"device":null,"user":"x","config":[],"more_apps":{"items":{"a":1}},"promotion":[]}""")
        assertNull(p.device)
        assertNull(p.user)
        assertNull(p.promotion)
        assertTrue(p.moreApps.isEmpty())
        assertEquals(AuthMode.NONE, p.auth.mode)
    }
}
