package com.codesphere.sdk

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.ResponseMeta
import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LaunchControllerTest {
    private class MemoryPrefs : KeyValueStore {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private class MemoryPayload(var json: String? = null) : PayloadStore {
        override fun read() = json
        override fun write(json: String) {
            this.json = json
        }
    }

    private val meta = ResponseMeta("r", null)

    private fun payload(update: String = "none", latest: Int = 10, moreItems: String? = """[{"id":2,"name":"PDF","package_name":"p"}]""", session: String = "none") =
        CodesphereJson.parseToJsonElement(
            """{"device":{"id":1},"user":null,"config":{"update":{"status":"$update","latest_version":$latest},"topics":["all"],"auth":{"mode":"optional","session":"$session","signup_fields":[]}},
               "promotion":null,"notifications_unread":2,"more_apps":{"version":"v1","items":$moreItems},"received":{"events":0}}""",
        ).jsonObject

    private fun err(code: ErrorCode, status: Int, retryAfter: Long? = null) =
        ApiResult.Err(ApiError(code, code.wire, "x", status, retryAfterSeconds = retryAfter))

    private class Harness(scope: TestScope, val replies: ArrayDeque<ApiResult<JsonObject>>, val store: MemoryPayload = MemoryPayload(), version: Int = 5) {
        val prefs = MemoryPrefs()
        val bodies = mutableListOf<JsonObject>()
        var clock = 0L
        var invalidSessions = 0
        val controller = LaunchController(
            scope = scope.backgroundScope,
            call = { body -> bodies += body; replies.removeFirst() },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = store,
            currentVersion = { version },
            logger = CodesphereLogger.Silent,
            now = { clock },
            onSessionInvalid = { invalidSessions++ },
            random = ZeroRandom,
        )
    }

    @Test
    fun `does not call before the first foreground, then caches the fresh payload`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(), meta))))
        h.controller.start()
        runCurrent()
        assertEquals(LaunchState.Loading, h.controller.state.value)
        assertTrue(h.bodies.isEmpty())

        h.controller.onForeground()
        runCurrent()
        val ready = h.controller.state.value as LaunchState.Ready
        assertFalse(ready.fromCache)
        assertEquals(2, ready.payload.notificationsUnread)
        assertTrue(h.store.json!!.contains("\"notifications_unread\":2"))
    }

    @Test
    fun `shows the cache at once and keeps it while offline, retrying with backoff`() = runTest {
        val store = MemoryPayload(payload().toString())
        val h = Harness(this, ArrayDeque(listOf(err(ErrorCode.NETWORK, 0), err(ErrorCode.SERVER_ERROR, 500), ApiResult.Ok(payload(), meta))), store)
        h.controller.start()
        runCurrent()
        assertTrue((h.controller.state.value as LaunchState.Ready).fromCache)

        h.controller.onForeground()
        runCurrent()
        val offline = h.controller.state.value as LaunchState.Ready
        assertTrue(offline.fromCache)
        assertEquals(ErrorCode.NETWORK, offline.lastError?.code)

        idle()
        assertEquals(3, h.bodies.size)
        assertFalse((h.controller.state.value as LaunchState.Ready).fromCache)
    }

    @Test
    fun `no cache and a client error means Failed without retry`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(err(ErrorCode.APP_UNKNOWN, 401))))
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertEquals(ErrorCode.APP_UNKNOWN, (h.controller.state.value as LaunchState.Failed).error.code)
        assertEquals(1, h.bodies.size)
    }

    @Test
    fun `429 waits Retry-After`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(err(ErrorCode.RATE_LIMITED, 429, retryAfter = 120), ApiResult.Ok(payload(), meta))))
        h.controller.start()
        h.controller.onForeground()
        runCurrent()
        advanceTimeBy(119_000)
        assertEquals(1, h.bodies.size)
        advanceTimeBy(2_000)
        assertEquals(2, h.bodies.size)
    }

    @Test
    fun `app_archived pauses calls for about an hour, then checks again`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(err(ErrorCode.APP_ARCHIVED, 410), ApiResult.Ok(payload(), meta))))
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertTrue(h.controller.state.value is LaunchState.Failed)
        assertEquals(ErrorCode.APP_ARCHIVED, h.controller.archivedError()?.code)
        h.controller.refresh()
        idle()
        assertEquals(1, h.bodies.size)

        h.clock += 47 * 60_000
        assertEquals(ErrorCode.APP_ARCHIVED, h.controller.archivedError()?.code)
        h.clock += 2 * 60_000
        idle()
        assertNull(h.controller.archivedError())
        assertEquals(2, h.bodies.size)
        assertTrue(h.controller.state.value is LaunchState.Ready)
    }

    @Test
    fun `a cold start checks an archived app again`() = runTest {
        val first = Harness(this, ArrayDeque(listOf(err(ErrorCode.APP_ARCHIVED, 410))))
        first.controller.start()
        first.controller.onForeground()
        runCurrent()
        first.controller.onBackground()
        val second = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(), meta))))
        second.controller.start()
        second.controller.onForeground()
        runCurrent()
        assertEquals(1, second.bodies.size)
    }

    @Test
    fun `503 honours Retry-After`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(err(ErrorCode.SERVICE_UNAVAILABLE, 503, retryAfter = 90), ApiResult.Ok(payload(), meta))))
        h.controller.start()
        h.controller.onForeground()
        runCurrent()
        advanceTimeBy(89_000)
        assertEquals(1, h.bodies.size)
        advanceTimeBy(2_000)
        assertEquals(2, h.bodies.size)
    }

    @Test
    fun `calls again only after 30 minutes in the background`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(), meta), ApiResult.Ok(payload(), meta))))
        h.controller.start()
        h.controller.onForeground()
        idle()

        h.controller.onBackground()
        h.clock += 10 * 60_000
        h.controller.onForeground()
        idle()
        assertEquals(1, h.bodies.size)

        h.controller.onBackground()
        h.clock += 31 * 60_000
        h.controller.onForeground()
        idle()
        assertEquals(2, h.bodies.size)
    }

    @Test
    fun `unchanged more_apps keeps the cached list and sends its version`() = runTest {
        val store = MemoryPayload(payload().toString())
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(moreItems = "null"), meta))), store)
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertEquals("v1", h.bodies.single()["more_apps_version"]!!.jsonPrimitive.content)
        val apps = (h.controller.state.value as LaunchState.Ready).payload.moreApps
        assertEquals("PDF", apps.single().name)
    }

    @Test
    fun `update policy ignores a cached force once this build is current`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(update = "force", latest = 5), meta))), version = 5)
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertEquals(UpdatePolicy.None, h.controller.update.value)
    }

    @Test
    fun `soft update is exposed`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(update = "soft", latest = 9), meta))), version = 5)
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertEquals(UpdatePolicy.Soft(9, null), h.controller.update.value)
    }

    @Test
    fun `invalid session drops the token`() = runTest {
        val h = Harness(this, ArrayDeque(listOf(ApiResult.Ok(payload(session = "invalid"), meta))))
        h.controller.start()
        h.controller.onForeground()
        idle()
        assertEquals(1, h.invalidSessions)
    }

    @Test
    fun `merge leaves a fresh list alone`() {
        val merged = LaunchController.mergeMoreApps(payload(moreItems = "[]"), payload())
        assertEquals("[]", merged["more_apps"]!!.jsonObject["items"].toString())
        assertNull(LaunchController.mergeMoreApps(JsonObject(emptyMap()), payload())["more_apps"])
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.idle() {
    advanceTimeBy(3_600_000)
    runCurrent()
}

internal object ZeroRandom : kotlin.random.Random() {
    override fun nextBits(bitCount: Int): Int = 0
}
