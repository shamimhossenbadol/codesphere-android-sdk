package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Headers
import okhttp3.HttpUrl
import java.util.concurrent.atomic.AtomicInteger

/**
 * Request/response log for debug builds (`CodesphereConfig(debug = true)`), one block per request
 * and one per answer, matched by `#id`:
 *
 * ```
 * ┌─▶ #3 POST https://…/api/v1/auth/login (attempt 1)
 * │ X-App-Key: ••••3f9a
 * │ { "email": "rahim@example.com", "password": "•••" }
 * └─ 58 B
 * ┌─◀ #3 200 OK POST /api/v1/auth/login · 412 ms · request_id 7c1e…
 * │ { "data": { "token": "cs1_••••Qx2w", … } }
 * └─ 2.1 KB
 * ```
 *
 * Secrets never appear: API key, bearer token, passwords, reset codes and tokens are masked.
 */
internal class HttpLog(private val logger: CodesphereLogger, val enabled: Boolean) {
    private val ids = AtomicInteger()

    fun nextId(): Int = ids.incrementAndGet()

    fun request(id: Int, attempt: Int, method: String, url: HttpUrl, headers: Headers, body: ByteArray?) {
        if (!enabled) return
        emit(
            buildString {
                append("┌─▶ #").append(id).append(' ').append(method).append(' ').append(url)
                if (attempt > 1) append(" (attempt ").append(attempt).append(')')
                headers.forEach { (name, value) -> line("$name: ${maskHeader(name, value)}") }
                body?.let { appendBody(String(it, Charsets.UTF_8)) }
                append("\n└─ ").append(size(body?.size ?: 0))
            },
        )
    }

    fun response(id: Int, method: String, url: HttpUrl, status: Int, millis: Long, requestId: String?, body: String) {
        if (!enabled) return
        emit(
            buildString {
                append("┌─◀ #").append(id).append(' ').append(status).append(' ').append(reason(status))
                append(' ').append(method).append(' ').append(url.encodedPath)
                append(" · ").append(millis).append(" ms")
                requestId?.let { append(" · request_id ").append(it) }
                appendBody(body)
                append("\n└─ ").append(size(body.toByteArray().size))
            },
            if (status in 200..399) CodesphereLogger.Level.DEBUG else CodesphereLogger.Level.WARN,
        )
    }

    fun failure(id: Int, method: String, url: HttpUrl, millis: Long, error: Throwable) {
        if (!enabled) return
        emit(
            "✕ #$id $method ${url.encodedPath} · no answer after $millis ms: ${error.javaClass.simpleName}: ${error.message.orEmpty()}",
            CodesphereLogger.Level.WARN,
        )
    }

    fun refused(id: Int, method: String, path: String, why: String) {
        if (!enabled) return
        emit("✕ #$id $method $path · not sent: $why", CodesphereLogger.Level.WARN)
    }

    fun retry(id: Int, method: String, path: String, nextAttempt: Int, waitMillis: Long, after: String) {
        if (!enabled) return
        emit("↻ #$id $method $path · attempt $nextAttempt in $waitMillis ms (after $after)")
    }

    private fun emit(text: String, level: CodesphereLogger.Level = CodesphereLogger.Level.DEBUG) =
        logger.log(level, text, null)

    private fun StringBuilder.line(text: String) {
        append("\n│ ").append(text)
    }

    private fun StringBuilder.appendBody(text: String) {
        if (text.isEmpty()) return
        val shown = runCatching { PRETTY.encodeToString(JsonElement.serializer(), redact(CodesphereJson.parseToJsonElement(text))) }
            .getOrElse { text } // not JSON (a proxy's HTML page): shown as it came
        val cut = if (shown.length > MAX_BODY_CHARS) shown.take(MAX_BODY_CHARS) + "\n… ${shown.length - MAX_BODY_CHARS} more characters" else shown
        cut.lineSequence().forEach { line(it) }
    }

    internal companion object {
        private const val MAX_BODY_CHARS = 12_000
        private val PRETTY = Json { prettyPrint = true; prettyPrintIndent = "  " }
        private val SECRET_KEYS = setOf("password", "current_password", "new_password", "code")
        private val TOKEN_KEYS = setOf("token", "fcm_token")

        fun maskHeader(name: String, value: String): String = when (name.lowercase()) {
            "x-app-key" -> "••••" + value.takeLast(4)
            "authorization" -> value.substringBefore(' ') + " " + maskToken(value.substringAfter(' '))
            else -> value
        }

        fun maskToken(token: String): String =
            if (token.length <= 12) "•••" else token.take(4) + "••••" + token.takeLast(4)

        /** Masks passwords, reset codes and tokens anywhere in a body. */
        fun redact(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(
                element.mapValues { (key, value) ->
                    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                    when {
                        key in SECRET_KEYS && text != null -> JsonPrimitive("•••")
                        key in TOKEN_KEYS && text != null -> JsonPrimitive(maskToken(text))
                        else -> redact(value)
                    }
                },
            )
            is JsonArray -> JsonArray(element.map(::redact))
            else -> element
        }

        fun size(bytes: Int): String = when {
            bytes < 1024 -> "$bytes B"
            else -> "%.1f KB".format(java.util.Locale.US, bytes / 1024.0)
        }

        fun reason(status: Int): String = when (status) {
            200 -> "OK"
            201 -> "Created"
            202 -> "Accepted"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            410 -> "Gone"
            413 -> "Payload Too Large"
            422 -> "Unprocessable"
            429 -> "Too Many Requests"
            500 -> "Server Error"
            502 -> "Bad Gateway"
            503 -> "Unavailable"
            504 -> "Gateway Timeout"
            else -> ""
        }
    }
}
