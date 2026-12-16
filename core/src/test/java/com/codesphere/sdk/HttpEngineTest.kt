package com.codesphere.sdk

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.ServerClock
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpEngineTest {
    private val server = MockWebServer()
    private val sleeps = mutableListOf<Long>()
    private var token: String? = null
    private var archived = false
    private var authRequiredCalls = 0
    private lateinit var engine: HttpEngine

    @Serializable
    data class Book(val id: Int, val title: String)

    @Before
    fun setUp() {
        server.start()
        engine = newEngine()
    }

    @After
    fun tearDown() = server.close()

    private fun newEngine() = HttpEngine(
        client = OkHttpClient(),
        baseUrl = server.url("/api/v1/"),
        headers = { mapOf("X-App-Key" to "key_1", "X-Install-Id" to "inst", "X-App-Version" to "7", "X-Platform" to "android") },
        token = { token },
        clock = ServerClock(),
        logger = CodesphereLogger.Silent,
        sleep = { sleeps += it },
        refuse = { if (archived) ApiError.local(ErrorCode.APP_ARCHIVED, "retired", 410) else null },
        onArchived = { archived = true },
        onAuthRequired = { authRequiredCalls++ },
    )

    private fun json(status: Int, body: String, vararg headers: Pair<String, String>) =
        MockResponse.Builder().code(status).body(body).addHeader("Content-Type", "application/json").apply {
            headers.forEach { (k, v) -> addHeader(k, v) }
        }.build()

    private val meta = """"meta":{"request_id":"req-1","server_time":"2026-12-07T10:00:00.000Z"}"""

    @Test
    fun `sends headers, token and parses the envelope`() = runTest {
        token = "cs1_abc"
        server.enqueue(json(200, """{"data":{"id":12,"title":"Riyad","extra":true},$meta}"""))

        val result = engine.execute(HttpMethod.GET, "/m/islamic-pdf/books/12", Book.serializer(), query = mapOf("lang" to "bn", "skip" to null))

        val ok = result as ApiResult.Ok
        assertEquals(Book(12, "Riyad"), ok.data)
        assertEquals("req-1", ok.meta.requestId)
        val request = server.takeRequest()
        assertEquals("/api/v1/m/islamic-pdf/books/12?lang=bn", request.url.encodedPath + "?" + request.url.encodedQuery)
        assertEquals("key_1", request.headers["X-App-Key"])
        assertEquals("Bearer cs1_abc", request.headers["Authorization"])
        assertEquals("android", request.headers["X-Platform"])
    }

    @Test
    fun `maps error envelope with details and request id`() = runTest {
        server.enqueue(json(422, """{"error":{"code":"validation_failed","message":"bad","details":{"profile.phone":["Enter a phone."]}},$meta}"""))

        val error = (engine.execute(HttpMethod.POST, "auth/signup", JsonObject.serializer()) as ApiResult.Err).error

        assertEquals(ErrorCode.VALIDATION_FAILED, error.code)
        assertEquals("Enter a phone.", error.fieldError("profile.phone"))
        assertEquals("req-1", error.requestId)
        assertTrue(sleeps.isEmpty())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `unknown code keeps its raw code and status`() = runTest {
        server.enqueue(json(409, """{"error":{"code":"book_locked","message":"x"},$meta}"""))
        val error = (engine.execute(HttpMethod.GET, "x", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.UNKNOWN, error.code)
        assertEquals("book_locked", error.rawCode)
        assertEquals(409, error.status)
    }

    @Test
    fun `an unknown 401 code never signs out, only auth_required does`() = runTest {
        server.enqueue(json(401, """{"error":{"code":"token_rotated","message":"x"},$meta}"""))
        val error = (engine.execute(HttpMethod.GET, "me", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.UNKNOWN, error.code)
        assertEquals(401, error.status)
        assertEquals(0, authRequiredCalls)
    }

    @Test
    fun `an unknown 5xx code is still retried`() = runTest {
        server.enqueue(json(502, """{"error":{"code":"upstream_down","message":"x"},$meta}"""))
        server.enqueue(json(200, """{"data":{},$meta}"""))
        val result = engine.execute(HttpMethod.GET, "x", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 2))
        assertTrue(result is ApiResult.Ok)
        assertEquals(1, sleeps.size)
    }

    @Test
    fun `503 waits Retry-After with jitter, even for a POST`() = runTest {
        server.enqueue(json(503, """{"error":{"code":"service_unavailable","message":"x"},$meta}""", "Retry-After" to "4"))
        server.enqueue(json(200, """{"data":{},$meta}"""))
        val result = engine.execute(HttpMethod.POST, "x", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 2))
        assertTrue(result is ApiResult.Ok)
        assertTrue(sleeps.single() in 4_000L..5_050L)
    }

    @Test
    fun `retries 503 with backoff then succeeds`() = runTest {
        server.enqueue(json(503, """{"error":{"code":"service_unavailable","message":"x"},$meta}"""))
        server.enqueue(json(500, "<html>gateway</html>"))
        server.enqueue(json(200, """{"data":{"ok":true},$meta}"""))

        val result = engine.execute(HttpMethod.GET, "x", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 3))

        assertTrue(result is ApiResult.Ok)
        assertEquals(3, server.requestCount)
        assertEquals(2, sleeps.size)
        assertTrue(sleeps[0] in 1_000..2_000)
        assertTrue(sleeps[1] in 2_000..4_000)
    }

    @Test
    fun `waits Retry-After on 429`() = runTest {
        server.enqueue(json(429, """{"error":{"code":"rate_limited","message":"x"},$meta}""", "Retry-After" to "3"))
        server.enqueue(json(200, """{"data":{},$meta}"""))

        val result = engine.execute(HttpMethod.GET, "x", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 2))

        assertTrue(result is ApiResult.Ok)
        assertTrue(sleeps.single() in 3_000L..3_850L)
    }

    @Test
    fun `long Retry-After is returned, not waited`() = runTest {
        server.enqueue(json(429, """{"error":{"code":"rate_limited","message":"x"},$meta}""", "Retry-After" to "900"))
        val error = (engine.execute(HttpMethod.GET, "x", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.RATE_LIMITED, error.code)
        assertEquals(900L, error.retryAfterSeconds)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun `POST is not retried after a 500`() = runTest {
        server.enqueue(json(500, """{"error":{"code":"server_error","message":"x"},$meta}"""))
        val result = engine.execute(HttpMethod.POST, "x", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 3))
        assertEquals(ErrorCode.SERVER_ERROR, (result as ApiResult.Err).error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `non-envelope 4xx is an invalid response`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).body("<html>Not found</html>").build())
        val error = (engine.execute(HttpMethod.GET, "x", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.INVALID_RESPONSE, error.code)
        assertFalse(error.isRetryable)
    }

    @Test
    fun `wrong data shape is an invalid response`() = runTest {
        server.enqueue(json(200, """{"data":{"id":"not-a-number"},$meta}"""))
        val error = (engine.execute(HttpMethod.GET, "x", Book.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.INVALID_RESPONSE, error.code)
    }

    @Test
    fun `network failure is retryable and reported as NETWORK`() = runTest {
        val url = server.url("/api/v1/")
        server.close()
        val offline = HttpEngine(OkHttpClient(), url, { emptyMap() }, { null }, ServerClock(), CodesphereLogger.Silent, sleep = { sleeps += it })
        val error = (offline.execute(HttpMethod.POST, "bootstrap", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 2)) as ApiResult.Err).error
        assertEquals(ErrorCode.NETWORK, error.code)
        assertEquals(1, sleeps.size)
    }

    @Test
    fun `body over 256 KB is refused locally`() = runTest {
        val big = buildJsonObject { put("blob", "x".repeat(HttpEngine.MAX_BODY_BYTES)) }
        val error = (engine.execute(HttpMethod.POST, "bootstrap", JsonObject.serializer(), body = big) as ApiResult.Err).error
        assertEquals(ErrorCode.PAYLOAD_TOO_LARGE, error.code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `app_archived stops all later calls`() = runTest {
        server.enqueue(json(410, """{"error":{"code":"app_archived","message":"x"},$meta}"""))
        engine.execute(HttpMethod.GET, "x", JsonObject.serializer())
        val error = (engine.execute(HttpMethod.GET, "y", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.APP_ARCHIVED, error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `auth_required notifies the token owner`() = runTest {
        server.enqueue(json(401, """{"error":{"code":"auth_required","message":"x"},$meta}"""))
        engine.execute(HttpMethod.GET, "me", JsonObject.serializer())
        assertEquals(1, authRequiredCalls)
    }

    @Test
    fun `rejects paths that escape the API root`() = runTest {
        val error = (engine.execute(HttpMethod.GET, "https://evil.example/x", JsonObject.serializer()) as ApiResult.Err).error
        assertEquals(ErrorCode.BAD_REQUEST, error.code)
        assertEquals(ErrorCode.BAD_REQUEST, (engine.execute(HttpMethod.GET, "../admin", JsonObject.serializer()) as ApiResult.Err).error.code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `clock offset comes from server_time`() = runTest {
        server.enqueue(json(200, """{"data":{},"meta":{"request_id":"r","server_time":"2000-01-01T00:00:00.000Z"}}"""))
        engine.execute(HttpMethod.GET, "x", JsonObject.serializer())
        assertTrue(engine.clock.offsetMillis < -1_000_000_000L)
        assertNull(null)
    }
}
