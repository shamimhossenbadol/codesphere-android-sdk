package com.codesphere.sdk.push

import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushTest {
    private class MemoryPrefs : PushPrefs {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private class FakePlatform(
        override val available: Boolean = true,
        var fcmToken: String? = "token-1",
        var enabled: Boolean = true,
    ) : PushPlatform {
        val subscribed = mutableListOf<String>()
        val unsubscribed = mutableListOf<String>()
        override suspend fun token() = fcmToken
        override suspend fun subscribe(topic: String) = subscribed.add(topic)
        override suspend fun unsubscribe(topic: String) = unsubscribed.add(topic)
        override fun notificationsEnabled() = enabled
    }

    private val sent = mutableListOf<JsonObject>()
    private val replies = ArrayDeque<SyncResult>()

    private fun controller(
        platform: FakePlatform,
        prefs: MemoryPrefs = MemoryPrefs(),
        known: Boolean = true,
        allowed: () -> Boolean = { true },
    ) = PushController(
        platform, prefs, { body -> sent += body; replies.removeFirstOrNull() ?: SyncResult.Sent },
        CodesphereLogger.Silent, deviceKnown = { known }, allowed = allowed,
    )

    @Test
    fun `an FCM tap needs the message id and sender extras`() {
        val extras = mapOf("notification_id" to " 32 ", "deep_link" to "app://book/12", "google.message_id" to "0:17|abc", "from" to "1234")
        val open = PushOpen.fromFcmIntent { extras[it] }!!
        assertEquals(32L, open.notificationId)
        assertEquals("app://book/12", open.deepLink)
        assertEquals("0:17_abc", open.key)

        assertNull(PushOpen.fromFcmIntent { (extras - "from")[it] })
        assertNull(PushOpen.fromFcmIntent { (extras - "google.message_id")[it] })
        assertNull(PushOpen.fromFcmIntent { mapOf("notification_id" to "5", "deep_link" to "app://x")[it] })
        assertNull(PushOpen.fromFcmIntent { (extras + ("notification_id" to "0"))[it] })
        assertNull(PushOpen.fromFcmIntent { (extras + ("notification_id" to "x"))[it] })
    }

    @Test
    fun `an SDK tap needs the per-install secret`() {
        val secret = "0123456789abcdef0123456789abcdef"
        val extras = mapOf("notification_id" to "5", "deep_link" to "app://x", "codesphere_open_secret" to secret)
        assertEquals("n5", PushOpen.fromOwnIntent({ extras[it] }, secret)!!.key)
        assertNull(PushOpen.fromOwnIntent({ (extras - "codesphere_open_secret")[it] }, secret))
        assertNull(PushOpen.fromOwnIntent({ (extras + ("codesphere_open_secret" to "guess"))[it] }, secret))
        assertNull(PushOpen.fromOwnIntent({ (extras + ("codesphere_open_secret" to secret.reversed()))[it] }, secret))
    }

    @Test
    fun `each tap is reported once, even when the activity comes back with the same intent`() {
        val opened = mutableListOf<Long>()
        val opens = PushOpens(MemoryPrefs(), { "s" }, { _, _ -> true }, onOpened = { opened += it })
        val tap = PushOpen("0:1", 32, null)

        assertTrue(opens.record(tap))
        assertFalse(opens.record(tap))
        assertTrue(opens.record(PushOpen("0:2", 33, null)))
        assertEquals(listOf(32L, 33L), opened)
    }

    @Test
    fun `a tap counted when the activity is created is reported once and still opens its link`() {
        val opened = mutableListOf<Long>()
        val opens = PushOpens(MemoryPrefs(), { "s" }, { _, _ -> true }, onOpened = { opened += it })
        val extras = mapOf("notification_id" to "32", "google.message_id" to "0:1", "from" to "1234")
        val tap = PushOpen("0:1", 32, null)

        opens.countEarly { extras[it] }
        assertEquals(listOf(32L), opened)
        assertTrue(opens.claim(tap))
        opens.countEarly { extras[it] }
        assertFalse(opens.claim(tap))
        assertEquals(listOf(32L), opened)
    }

    @Test
    fun `the launch carries token and permission, and a confirmed state sends nothing more`() = runTest {
        val fresh = controller(FakePlatform(), known = false)
        fresh.refreshToken()
        val fields = fresh.launchFields()
        assertEquals("token-1", fields["fcm_token"]!!.jsonPrimitive.content)
        assertEquals("true", fields["push_enabled"]!!.jsonPrimitive.content)
        fresh.onLaunchSucceeded(emptyList())
        fresh.sync()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a new token or a permission change between launches is sent once`() = runTest {
        val platform = FakePlatform()
        val push = controller(platform)
        push.launchFields()
        push.onLaunchSucceeded(emptyList())

        push.onNewToken("token-2")
        assertEquals("token-2", sent.single()["fcm_token"]!!.jsonPrimitive.content)
        push.sync()
        assertEquals(1, sent.size)

        platform.enabled = false
        push.sync()
        assertEquals("false", sent.last()["push_enabled"]!!.jsonPrimitive.content)
        assertEquals(false, push.enabled.value)
    }

    @Test
    fun `an unknown device leaves the state for the launch call`() = runTest {
        val prefs = MemoryPrefs()
        val push = controller(FakePlatform(), prefs)
        replies += SyncResult.DeviceUnknown
        push.onNewToken("token-9")
        assertEquals(1, sent.size)
        assertNull(prefs.getString(PushController.KEY_SYNCED))
        assertEquals("token-9", push.launchFields()["fcm_token"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the kill switch stops syncing and topics`() = runTest {
        val platform = FakePlatform()
        val push = controller(platform, allowed = { false })
        push.onNewToken("token-3")
        push.syncTopics(listOf("all"))
        assertTrue(sent.isEmpty())
        assertTrue(platform.subscribed.isEmpty())
    }

    @Test
    fun `topics follow the console and are made again for a new token`() = runTest {
        val platform = FakePlatform()
        val push = controller(platform, known = false)
        push.refreshToken()

        push.syncTopics(listOf("all", "app_islamic-pdf", "bad topic!"))
        assertEquals(listOf("all", "app_islamic-pdf"), platform.subscribed)

        push.syncTopics(listOf("all", "app_islamic-pdf"))
        assertEquals(2, platform.subscribed.size)

        push.syncTopics(listOf("all"))
        assertEquals(listOf("app_islamic-pdf"), platform.unsubscribed)

        push.onNewToken("token-2")
        push.syncTopics(listOf("all"))
        assertEquals(listOf("all", "app_islamic-pdf", "all"), platform.subscribed)
    }

    @Test
    fun `without Firebase there is no token, topic or request`() = runTest {
        val platform = FakePlatform(available = false)
        val push = controller(platform)
        push.refreshToken()
        push.onNewToken("x")
        push.syncTopics(listOf("all"))
        assertNull(push.launchFields()["fcm_token"])
        assertNull(push.token.value)
        assertTrue(platform.subscribed.isEmpty())
        assertTrue(sent.isEmpty())
    }
}
