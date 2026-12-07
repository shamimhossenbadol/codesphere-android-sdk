package com.codesphere.sdk

import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.HttpLog
import com.codesphere.sdk.internal.ServerClock
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpLogTest {
    private val server = MockWebServer()
    private val lines = mutableListOf<Pair<CodesphereLogger.Level, String>>()
    private val capture = CodesphereLogger { level, message, _ -> lines += level to message }
    private val token = "cs1_" + "a".repeat(39) + "Qx2w"

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun engine(enabled: Boolean) = HttpEngine(
        OkHttpClient(), server.url("/api/v1/"), { mapOf("X-App-Key" to "secretkey3f9a", "X-Install-Id" to "inst-1") },
        { token }, ServerClock(), capture, sleep = {}, log = HttpLog(capture, enabled),
    )

    private val meta = """"meta":{"request_id":"req-77","server_time":"2026-12-07T10:00:00.000Z"}"""

    @Test
    fun `a request and its answer are logged as matching blocks with secrets masked`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"data":{"token":"$token","user":{"email":"r@x.com"}},$meta}""").build())
        val body = buildJsonObject {
            put("email", "r@x.com")
            put("password", "hunter22")
        }
        engine(enabled = true).execute(HttpMethod.POST, "auth/login", JsonObject.serializer(), body = body, retry = RetryPolicy.None)

        val (_, request) = lines[0]
        assertTrue(request, request.startsWith("┌─▶ #1 POST http://"))
        assertTrue(request.contains("/api/v1/auth/login"))
        assertTrue(request.contains("X-App-Key: ••••3f9a"))
        assertTrue(request.contains("Authorization: Bearer cs1_••••Qx2w"))
        assertTrue(request.contains("X-Install-Id: inst-1"))
        assertTrue(request.contains("\"email\": \"r@x.com\""))
        assertTrue(request.contains("\"password\": \"•••\""))
        assertFalse(request.contains("hunter22") || request.contains("secretkey") || request.contains(token))

        val (level, answer) = lines[1]
        assertEquals(CodesphereLogger.Level.DEBUG, level)
        assertTrue(answer, answer.startsWith("┌─◀ #1 200 OK POST /api/v1/auth/login · "))
        assertTrue(answer.contains("request_id req-77"))
        assertTrue(answer.contains("\"token\": \"cs1_••••Qx2w\""))
        assertFalse(answer.contains(token))
    }

    @Test
    fun `errors are warnings, retries and network failures get their own line`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(503)
                .body("""{"error":{"code":"service_unavailable","message":"busy","details":{}},$meta}""").build(),
        )
        server.enqueue(MockResponse.Builder().code(200).body("""{"data":{},$meta}""").build())
        engine(enabled = true).execute(HttpMethod.GET, "notifications", JsonObject.serializer(), retry = RetryPolicy(maxAttempts = 2))

        assertEquals(CodesphereLogger.Level.WARN, lines[1].first)
        assertTrue(lines[1].second.startsWith("┌─◀ #1 503 Unavailable GET /api/v1/notifications"))
        assertTrue(lines[2].second, lines[2].second.startsWith("↻ #1 GET notifications · attempt 2 in "))
        assertTrue(lines[3].second.contains("(attempt 2)"))
        assertTrue(lines[4].second.startsWith("┌─◀ #1 200 OK"))

        lines.clear()
        server.close()
        engine(enabled = true).execute(HttpMethod.GET, "notifications", JsonObject.serializer(), retry = RetryPolicy.None)
        assertTrue(lines.last().second, lines.last().second.startsWith("✕ #1 GET /api/v1/notifications · no answer after "))
    }

    @Test
    fun `nothing is logged when debug is off`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"data":{},$meta}""").build())
        engine(enabled = false).execute(HttpMethod.GET, "notifications", JsonObject.serializer())
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `long messages are split for Logcat at line breaks`() {
        val message = (1..400).joinToString("\n") { "line $it " + "x".repeat(20) }
        val chunks = CodesphereLogger.chunk(message)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 3_800 })
        assertEquals(message, chunks.joinToString("\n"))
        assertEquals(listOf("short"), CodesphereLogger.chunk("short"))
    }
}
