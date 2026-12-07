package com.codesphere.sdk

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.ResponseMeta
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.DeviceInfo.Companion.text
import com.codesphere.sdk.internal.EventFactory
import com.codesphere.sdk.internal.Iso8601
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.internal.QueuedEvent
import com.codesphere.sdk.internal.QueuedSession
import com.codesphere.sdk.internal.SessionTracker
import com.codesphere.sdk.launch.LaunchState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsTest {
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
        AnalyticsQueue(store, backgroundScope, { now }, CodesphereLogger.Silent, ::newId)

    private fun event(n: Int, at: Long = now) = QueuedEvent("e_$n", Iso8601.format(at))

    // --- track() rules -------------------------------------------------------------------------

    @Test
    fun `valid event keeps typed props and skips nulls`() {
        val r = EventFactory.create("book_open", mapOf("book_id" to 12, "title" to "Riyad", "offline" to true, "rating" to 4.5, "gone" to null), now)
        val e = (r as EventFactory.Result.Ok).event
        assertEquals("book_open", e.name)
        assertEquals("2026-12-07T10:00:00.000Z", e.at)
        assertEquals("""{"book_id":12,"title":"Riyad","offline":true,"rating":4.5}""", e.props.toString())
    }

    @Test
    fun `event rules match the console`() {
        fun bad(name: String, props: Map<String, Any?> = emptyMap()) =
            EventFactory.create(name, props, now) is EventFactory.Result.Invalid
        assertTrue(bad("BookOpen"))
        assertTrue(bad("1st"))
        assertTrue(bad("a".repeat(61)))
        assertFalse(bad("a".repeat(60)))
        assertTrue(bad("ok", mapOf("Bad-Key" to 1)))
        assertTrue(bad("ok", mapOf("k" to "x".repeat(201))))
        assertTrue(bad("ok", (1..21).associate { "k$it" to it }))
        assertTrue(bad("ok", mapOf("k" to listOf(1))))
        assertTrue(bad("ok", mapOf("k" to Double.NaN)))
        assertTrue(bad("ok", (1..11).associate { "key_$it" to "y".repeat(190) }))
    }

    // --- queue -----------------------------------------------------------------------------------

    @Test
    fun `batch keeps its id and items across retries until delivered`() = runTest {
        val q = queue()
        q.addEvent(event(1))
        val first = q.prepare()
        q.addEvent(event(2)) // arrives while the batch is in flight
        val retry = q.prepare()
        assertEquals(first, retry)
        assertEquals(1, retry["events"]!!.jsonArray.size)

        q.delivered()
        val next = q.prepare()
        assertNotEquals(first["batch_id"], next["batch_id"])
        assertEquals("e_2", next["events"]!!.jsonArray.single().let { (it as JsonObject)["name"]!!.jsonPrimitive.content })
    }

    @Test
    fun `empty queue adds nothing to the body`() = runTest {
        assertEquals(JsonObject(emptyMap()), queue().prepare())
    }

    @Test
    fun `at most 100 events and 20 sessions per batch`() = runTest {
        val q = queue()
        repeat(150) { q.addEvent(event(it)) }
        repeat(25) { q.addSession(QueuedSession(newId(), Iso8601.format(now), 10)) }
        val body = q.prepare()
        assertEquals(100, body["events"]!!.jsonArray.size)
        assertEquals(20, (body["sessions"] as JsonArray).size)
        q.delivered()
        assertEquals(50, q.prepare()["events"]!!.jsonArray.size)
    }

    @Test
    fun `keeps at most 1000 events, dropping the oldest`() = runTest {
        val q = queue()
        repeat(1_005) { q.addEvent(event(it)) }
        assertEquals(1_000, q.size)
        val firstName = (q.prepare()["events"]!!.jsonArray.first() as JsonObject)["name"]!!.jsonPrimitive.content
        assertEquals("e_5", firstName)
    }

    @Test
    fun `events older than 7 days are dropped`() = runTest {
        val q = queue()
        q.addEvent(event(1, at = now - AnalyticsQueue.MAX_EVENT_AGE_MILLIS - 1))
        assertEquals(JsonObject(emptyMap()), q.prepare())
        assertEquals(0, q.size)
    }

    @Test
    fun `413 splits the batch with a new id and returns the rest to the queue`() = runTest {
        val q = queue()
        repeat(8) { q.addEvent(event(it)) }
        val first = q.prepare()
        assertTrue(q.tooLarge())
        val half = q.prepare()
        assertNotEquals(first["batch_id"], half["batch_id"])
        assertEquals(4, half["events"]!!.jsonArray.size)
        q.delivered()
        assertEquals(4, q.prepare()["events"]!!.jsonArray.size)
    }

    @Test
    fun `413 on a single item drops it`() = runTest {
        val q = queue()
        q.addEvent(event(1))
        q.prepare()
        assertTrue(q.tooLarge())
        assertEquals(JsonObject(emptyMap()), q.prepare())
        assertFalse(q.tooLarge())
    }

    @Test
    fun `survives a restart, in-flight batch included`() = runTest {
        val store = MemoryStore()
        val q = queue(store)
        q.addEvent(event(1))
        val batch = q.prepare()
        q.addEvent(event(2))
        q.flush()

        val reloaded = queue(store)
        assertEquals(batch, reloaded.prepare())
        assertEquals(2, reloaded.size)
    }

    @Test
    fun `writes are debounced`() = runTest {
        val store = MemoryStore()
        val q = queue(store)
        repeat(50) { q.addEvent(event(it)) }
        assertEquals(0, store.writes)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, store.writes)
    }

    @Test
    fun `unreadable queue file starts empty`() = runTest {
        assertEquals(0, queue(MemoryStore("{not json")).size)
    }

    // --- sessions --------------------------------------------------------------------------------

    private class Clock(var t: Long)

    private fun TestScope.tracker(q: AnalyticsQueue, prefs: KeyValueStore, clock: Clock, enabled: () -> Boolean = { true }) =
        SessionTracker(prefs, q, backgroundScope, { clock.t }, enabled, ::newId)

    private fun sessions(q: AnalyticsQueue) = q.snapshot().let { it.pendingSessions + (it.batch?.sessions ?: emptyList()) }

    @Test
    fun `foreground to background then away records one session`() = runTest {
        val q = queue()
        val prefs = MemoryPrefs()
        val clock = Clock(now)
        val t = tracker(q, prefs, clock)
        t.onForeground()
        clock.t += 412_000
        t.onBackground()
        assertTrue(sessions(q).isEmpty()) // may still resume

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

        tracker(q, prefs, clock).recover() // new process, no onBackground ever came
        assertEquals(95, sessions(q).single().durationSeconds)
    }

    @Test
    fun `sessions under a second and with analytics off are not recorded`() = runTest {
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

    // --- with the launch call ------------------------------------------------------------------

    private val payload = buildJsonObject { }

    @Test
    fun `launch sends the batch, retries with the same id and clears it on success`() = runTest {
        val q = queue()
        q.addEvent(event(1))
        val bodies = mutableListOf<JsonObject>()
        val replies = ArrayDeque<ApiResult<JsonObject>>(
            listOf(
                ApiResult.Err(ApiError(ErrorCode.NETWORK, "network", "x", 0)),
                ApiResult.Ok(payload, ResponseMeta("r", null)),
            ),
        )
        val launch = LaunchController(
            scope = backgroundScope,
            call = { bodies += it; replies.removeFirst() },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryStore(),
            prefs = MemoryPrefs(),
            currentVersion = 1,
            logger = CodesphereLogger.Silent,
            queue = q,
        )
        launch.start()
        launch.onForeground()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(2, bodies.size)
        assertEquals(bodies[0]["batch_id"], bodies[1]["batch_id"])
        assertEquals(bodies[0]["events"], bodies[1]["events"])
        assertTrue(launch.state.value is LaunchState.Ready)
        assertEquals(JsonObject(emptyMap()), q.prepare())
    }

    @Test
    fun `launch splits on 413 and sends again at once`() = runTest {
        val q = queue()
        repeat(10) { q.addEvent(event(it)) }
        val bodies = mutableListOf<JsonObject>()
        val replies = ArrayDeque<ApiResult<JsonObject>>(
            listOf(
                ApiResult.Err(ApiError(ErrorCode.PAYLOAD_TOO_LARGE, "payload_too_large", "x", 413)),
                ApiResult.Ok(payload, ResponseMeta("r", null)),
            ),
        )
        val launch = LaunchController(
            scope = backgroundScope,
            call = { bodies += it; replies.removeFirst() },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryStore(),
            prefs = MemoryPrefs(),
            currentVersion = 1,
            logger = CodesphereLogger.Silent,
            queue = q,
        )
        launch.start()
        launch.onForeground()
        runCurrent()

        assertEquals(2, bodies.size)
        assertEquals(10, bodies[0]["events"]!!.jsonArray.size)
        assertEquals(5, bodies[1]["events"]!!.jsonArray.size)
        assertEquals(5, q.size)
    }

    // --- device body -------------------------------------------------------------------------------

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
