package com.codesphere.sdk

import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.Engagement
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.Iso8601
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.LinkOpener
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.internal.QueuedEvent
import com.codesphere.sdk.internal.ServerClock
import com.codesphere.sdk.notifications.CodesphereNotifications
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsTest {
    private val server = MockWebServer()

    private class MemoryPrefs : KeyValueStore {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private class MemoryStore(var json: String? = null) : PayloadStore {
        override fun read() = json
        override fun write(json: String) {
            this.json = json
        }
    }

    private val now = Iso8601.parse("2026-12-07T10:00:00.000Z")!!
    private var ids = 0
    private fun newId() = "00000000-0000-4000-8000-%012d".format(++ids)

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private val meta = """"meta":{"request_id":"r","server_time":"2026-12-07T10:00:00.000Z"}"""

    private fun ok(data: String) = server.enqueue(MockResponse.Builder().code(200).body("""{"data":$data,$meta}""").build())
    private fun err(status: Int, code: String) = server.enqueue(
        MockResponse.Builder().code(status).body("""{"error":{"code":"$code","message":"x","details":{}},$meta}""").build(),
    )

    private fun engine() = HttpEngine(
        OkHttpClient(), server.url("/api/v1/"), { mapOf("X-App-Key" to "k") }, { null },
        ServerClock(), CodesphereLogger.Silent, sleep = {},
    )

    private fun TestScope.queue() = AnalyticsQueue(MemoryStore(), backgroundScope, { now }, CodesphereLogger.Silent, ::newId)

    private fun event(name: String) = QueuedEvent(name, "2026-12-07T09:00:00.000Z")

    @Test
    fun `reads and taps ride on the launch under the batch id and are forgotten after a 2xx`() = runTest {
        val q = queue()
        q.addRead(listOf(31, 30, 31))
        q.addOpened(32)
        q.addPromotionShown(4)

        val body = q.prepare()
        assertEquals("00000000-0000-4000-8000-000000000001", body["batch_id"]!!.jsonPrimitive.content)
        assertEquals(listOf(31L, 30L), body["notifications_read"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertEquals(listOf(32L), body["notifications_opened"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertEquals(listOf(4L), body["promotions_shown"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertNull(body["events"])

        q.addRead(listOf(29))
        assertEquals(body, q.prepare())
        q.delivered()
        val next = q.prepare()
        assertNotEquals(body["batch_id"], next["batch_id"])
        assertEquals(listOf(29L), next["notifications_read"]!!.jsonArray.map { it.jsonPrimitive.long })
        q.delivered()
        assertEquals(JsonObject(emptyMap()), q.prepare())
    }

    @Test
    fun `mark all read replaces single reads and keeps to the server caps`() = runTest {
        val q = queue()
        q.addRead((1L..250L).toList())
        q.addOpened(7)
        var body = q.prepare()
        assertEquals(Engagement.MAX_READ, body["notifications_read"]!!.jsonArray.size)
        q.delivered()
        body = q.prepare()
        assertEquals(50, body["notifications_read"]!!.jsonArray.size)
        q.delivered()

        q.addRead(listOf(5, 6))
        q.addReadAll()
        body = q.prepare()
        assertEquals(true, body["notifications_read_all"]!!.jsonPrimitive.content.toBoolean())
        assertNull(body["notifications_read"])
    }

    @Test
    fun `turning analytics off keeps engagement and its batch id`() = runTest {
        val q = queue()
        q.addEvent(event("book_open"))
        q.addRead(listOf(3))
        val first = q.prepare()
        assertEquals(1, first["events"]!!.jsonArray.size)

        q.clearAnalytics()
        val after = q.prepare()
        assertEquals(first["batch_id"], after["batch_id"])
        assertNull(after["events"])
        assertEquals(listOf(3L), after["notifications_read"]!!.jsonArray.map { it.jsonPrimitive.long })

        q.delivered()
        q.addEvent(event("book_open"))
        q.prepare()
        q.clearAnalytics()
        assertEquals(JsonObject(emptyMap()), q.prepare())
    }

    @Test
    fun `a 413 never drops engagement`() = runTest {
        val q = queue()
        q.addEvent(event("huge"))
        q.addOpened(9)
        q.prepare()
        assertTrue(q.tooLarge())
        val body = q.prepare()
        assertNull(body["events"])
        assertEquals(listOf(9L), body["notifications_opened"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertFalse(q.tooLarge())
    }

    private inner class Inbox(scope: TestScope) {
        val queue = scope.queue()
        val launch = LaunchController(
            scope = scope.backgroundScope,
            call = { error("no bootstrap here") },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryStore(),
            currentVersion = { 1 },
            logger = CodesphereLogger.Silent,
        )
        val opened = mutableListOf<String>()
        val notifications = CodesphereNotifications(
            engine(), queue, launch.state, RetryPolicy.None,
            LinkOpener { _, link -> opened.add(link) }, scope.backgroundScope,
        )

        suspend fun launchWithUnread(count: Int) =
            launch.accept(Json.parseToJsonElement("""{"device":{"id":9},"notifications_unread":$count}""").jsonObject)
    }

    @Test
    fun `unread follows the launch count, local reads, mark all and pushes`() = runTest {
        val box = Inbox(this)
        box.launchWithUnread(3)
        runCurrent()
        assertEquals(3, box.notifications.unread.value)

        box.notifications.markRead(41)
        box.notifications.markRead(41)
        assertEquals(2, box.notifications.unread.value)

        box.notifications.onPushReceived()
        assertEquals(3, box.notifications.unread.value)

        box.notifications.markAllRead()
        assertEquals(0, box.notifications.unread.value)

        box.queue.prepare()
        box.queue.delivered()
        box.launchWithUnread(1)
        runCurrent()
        assertEquals(1, box.notifications.unread.value)
    }

    @Test
    fun `a page shows local reads and never counts a server-read item twice`() = runTest {
        val box = Inbox(this)
        ok(
            """{"items":[
              {"id":12,"title":"New book","body":"b","image_url":null,"deep_link":"app://book/12","sent_at":"2026-12-07T09:00:00.000Z","read":false},
              {"id":11,"title":"Old","body":"b","image_url":null,"deep_link":null,"sent_at":"2026-12-06T09:00:00.000Z","read":true},
              {"id":10,"title":"Older","body":"b","image_url":null,"deep_link":null,"sent_at":"2026-12-05T09:00:00.000Z","read":false}
            ],"unread":2,"next_before":10}""",
        )
        box.notifications.markRead(listOf(10, 11))

        val page = (box.notifications.page() as ApiResult.Ok).data
        assertEquals("/api/v1/notifications", server.takeRequest().url.encodedPath)
        assertEquals(listOf(false, true, true), page.items.map { it.read })
        assertEquals(1, page.unread)
        assertEquals(1, box.notifications.unread.value)
        assertEquals(10L, page.nextBefore)

        ok("""{"items":[],"unread":2,"next_before":null}""")
        box.notifications.page(before = 10)
        assertEquals("10", server.takeRequest().url.queryParameter("before"))

        assertTrue(box.notifications.open(activity = android.app.Activity(), item = page.items[0]))
        assertEquals(listOf("app://book/12"), box.opened)
        assertEquals(0, box.notifications.unread.value)
    }

}
