package com.codesphere.sdk

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.ResponseMeta
import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.DeviceInfo.Companion.text
import com.codesphere.sdk.internal.EngagementQueue
import com.codesphere.sdk.internal.Iso8601
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.internal.QueuedSession
import com.codesphere.sdk.internal.SessionTracker
import com.codesphere.sdk.launch.LaunchState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EngagementQueueTest {
    private class MemoryStore(var json: String? = null) : PayloadStore {
        var writes = 0
        override fun read() = json
        override fun write(json: String) {
            writes++
            this.json = json
        }
    }

    private class MemoryPrefs : KeyValueStore {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private val now = Iso8601.parse("2026-12-07T10:00:00.000Z")!!
    private var ids = 0
    private fun newId() = "00000000-0000-4000-8000-%012d".format(++ids)

    private fun TestScope.queue(store: MemoryStore = MemoryStore()) =
        EngagementQueue(store, backgroundScope, CodesphereLogger.Silent, ::newId)

    private fun JsonObject.ids(key: String) = this[key]?.jsonArray?.map { it.jsonPrimitive.long }

    @Test
    fun `empty queue adds nothing to the body`() = runTest {
        assertEquals(JsonObject(emptyMap()), queue().prepare())
    }

    @Test
    fun `survives a restart, in-flight batch included`() = runTest {
        val store = MemoryStore()
        val q = queue(store)
        q.addOpened(1)
        val batch = q.prepare()
        q.addOpened(2)
        q.flush()

        val reloaded = queue(store)
        assertEquals(batch, reloaded.prepare())
        reloaded.delivered()
        assertEquals(listOf(2L), reloaded.prepare().ids("notifications_opened"))
    }

    @Test
    fun `events saved by an older sdk are dropped, visits and taps are kept`() = runTest {
        val event = """{"name":"book_open","at":"2026-12-07T09:00:00.000Z"}"""
        val visit = """{"id":"s","started_at":"2026-12-07T09:00:00.000Z","duration_seconds":9}"""
        val q = queue(
            MemoryStore(
                """{"pendingEvents":[$event],"pendingSessions":[$visit],"pendingEngagement":{"opened":[8]},
                    "batch":{"id":"b1","events":[$event],"sessions":[$visit],"engagement":{"opened":[7]}}}""",
            ),
        )
        val body = q.prepare()
        assertEquals(setOf("batch_id", "sessions", "notifications_opened"), body.keys)
        assertEquals(listOf(7L), body.ids("notifications_opened"))
        q.delivered()
        assertEquals(listOf(8L), q.prepare().ids("notifications_opened"))

        val onlyEvents = queue(MemoryStore("""{"batch":{"id":"b2","events":[$event]}}"""))
        assertEquals(JsonObject(emptyMap()), onlyEvents.prepare())
    }

    @Test
    fun `writes are debounced`() = runTest {
        val store = MemoryStore()
        val q = queue(store)
        repeat(50) { q.addOpened(it + 1L) }
        assertEquals(0, store.writes)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, store.writes)
    }

    @Test
    fun `unreadable queue file starts empty`() = runTest {
        assertEquals(JsonObject(emptyMap()), queue(MemoryStore("{not json")).prepare())
    }

    private class Clock(var t: Long)

    private fun TestScope.tracker(q: EngagementQueue, prefs: KeyValueStore, clock: Clock, enabled: () -> Boolean = { true }) =
        SessionTracker(prefs, q, backgroundScope, { clock.t }, enabled, ::newId)

    private fun sessions(q: EngagementQueue) =
        q.prepare()["sessions"]?.jsonArray.orEmpty().map { CodesphereJson.decodeFromJsonElement(QueuedSession.serializer(), it) }

    @Test
    fun `foreground to background then away records one session`() = runTest {
        val q = queue()
        val prefs = MemoryPrefs()
        val clock = Clock(now)
        val t = tracker(q, prefs, clock)
        t.onForeground()
        clock.t += 412_000
        t.onBackground()
        assertTrue(sessions(q).isEmpty())

        clock.t += 60_000
        t.onForeground()
        val s = sessions(q).single()
        assertEquals(412, s.durationSeconds)
        assertEquals(Iso8601.format(now), s.startedAt)
        t.onBackground()
    }

    @Test
    fun `coming back within 30 s continues the same session`() = runTest {
        val q = queue()
        val prefs = MemoryPrefs()
        val clock = Clock(now)
        val t = tracker(q, prefs, clock)
        t.onForeground()
        clock.t += 100_000
        t.onBackground()
        clock.t += 10_000
        t.onForeground()
        clock.t += 50_000
        t.onBackground()

        val restarted = tracker(q, prefs, clock)
        restarted.recover()
        assertEquals(160, sessions(q).single().durationSeconds)
    }

    @Test
    fun `a killed process reports its session up to the last heartbeat`() = runTest {
        val q = queue()
        val prefs = MemoryPrefs()
        val clock = Clock(now)
        val t = tracker(q, prefs, clock)
        t.onForeground()
        clock.t += 95_000
        advanceTimeBy(SessionTracker.HEARTBEAT_MILLIS * 3 + 1)
        runCurrent()

        tracker(q, prefs, clock).recover()
        assertEquals(95, sessions(q).single().durationSeconds)
    }

    @Test
    fun `sessions under a second and with visits switched off are not recorded`() = runTest {
        val q = queue()
        val clock = Clock(now)
        val short = tracker(q, MemoryPrefs(), clock)
        short.onForeground()
        clock.t += 400
        short.onBackground()
        clock.t += 60_000
        short.onForeground()
        assertTrue(sessions(q).isEmpty())
        short.onBackground()

        val off = tracker(q, MemoryPrefs(), clock, enabled = { false })
        off.onForeground()
        clock.t += 100_000
        off.onBackground()
        clock.t += 60_000
        off.onForeground()
        assertTrue(sessions(q).isEmpty())
        off.onBackground()
    }

    @Test
    fun `at most 20 visits per batch, and 100 kept`() = runTest {
        val q = queue()
        repeat(105) { q.addSession(QueuedSession("s$it", Iso8601.format(now), 10)) }
        assertEquals("s5", sessions(q).first().id)
        assertEquals(20, sessions(q).size)
        q.delivered()
        assertEquals("s25", sessions(q).first().id)
    }

    @Test
    fun `switching visits off keeps reads and taps and the batch id`() = runTest {
        val q = queue()
        q.addSession(QueuedSession("s", Iso8601.format(now), 10))
        q.addOpened(3)
        val first = q.prepare()
        q.clearSessions()
        val after = q.prepare()
        assertEquals(first["batch_id"], after["batch_id"])
        assertNull(after["sessions"])
        assertEquals(listOf(3L), after.ids("notifications_opened"))
    }

    @Test
    fun `launch sends the batch, retries with the same id and clears it on success`() = runTest {
        val q = queue()
        q.addOpened(1)
        val bodies = mutableListOf<JsonObject>()
        val replies = ArrayDeque<ApiResult<JsonObject>>(
            listOf(
                ApiResult.Err(ApiError(ErrorCode.NETWORK, "network", "x", 0)),
                ApiResult.Ok(JsonObject(emptyMap()), ResponseMeta("r", null)),
            ),
        )
        val launch = LaunchController(
            scope = backgroundScope,
            call = { bodies += it; replies.removeFirst() },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryStore(),
            currentVersion = { 1 },
            logger = CodesphereLogger.Silent,
            queue = q,
        )
        launch.start()
        launch.onForeground()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(2, bodies.size)
        assertEquals(bodies[0], bodies[1])
        assertTrue(launch.state.value is LaunchState.Ready)
        assertEquals(JsonObject(emptyMap()), q.prepare())
    }

    @Test
    fun `device fields are trimmed to the console's limits and blanks left out`() {
        val body = buildJsonObject {
            text("manufacturer", "m".repeat(80), 60)
            text("device_model", "  ", 100)
            text("locale", null, 20)
            text("timezone", " Asia/Dhaka ", 40)
        }
        assertEquals(60, body["manufacturer"]!!.jsonPrimitive.content.length)
        assertNull(body["device_model"])
        assertNull(body["locale"])
        assertEquals("Asia/Dhaka", body["timezone"]!!.jsonPrimitive.content)
    }
}
