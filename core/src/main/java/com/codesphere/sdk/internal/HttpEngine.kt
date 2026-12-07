package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.ResponseMeta
import com.codesphere.sdk.api.RetryPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The one place that speaks HTTP to the console: headers, the envelope, typed errors, retries,
 * `Retry-After`, the 256 KB body cap and clock correction. Pure JVM (no Android types) for tests.
 */
internal class HttpEngine(
    private val client: OkHttpClient,
    val baseUrl: HttpUrl,
    private val headers: () -> Map<String, String>,
    private val token: () -> String?,
    val clock: ServerClock,
    private val logger: CodesphereLogger,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val isArchived: () -> Boolean = { false },
    private val onArchived: () -> Unit = {},
    private val onAuthRequired: () -> Unit = {},
    private val log: HttpLog = HttpLog(logger, enabled = false),
) {
    suspend fun <T> execute(
        method: HttpMethod,
        path: String,
        deserializer: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        retry: RetryPolicy = RetryPolicy.Interactive,
        idempotent: Boolean = method.idempotent,
    ): ApiResult<T> {
        var attempt = 0
        val id = log.nextId()
        while (true) {
            val result = once(id, attempt + 1, method, path, query, body, deserializer)
            val error = (result as? ApiResult.Err)?.error ?: return result
            if (attempt + 1 >= retry.maxAttempts) return result
            val wait: Long = when {
                error.code == ErrorCode.RATE_LIMITED ->
                    error.retryAfterSeconds?.times(1_000)?.takeIf { it <= retry.maxRetryAfterMillis }
                        ?: return result
                !error.code.isRetryable -> return result
                // A non-idempotent call is retried only when the server surely did not act on it.
                !idempotent && !surelyNotProcessed(error) -> return result
                else -> retry.delayFor(attempt)
            }
            if (log.enabled) {
                log.retry(id, method.name, path, attempt + 2, wait, error.rawCode)
            } else {
                logger.log(
                    CodesphereLogger.Level.DEBUG,
                    "retry ${method.name} $path in ${wait}ms after ${error.rawCode}",
                    null,
                )
            }
            sleep(wait)
            attempt++
        }
    }

    private fun surelyNotProcessed(error: ApiError): Boolean = when (error.code) {
        ErrorCode.SERVICE_UNAVAILABLE -> true
        ErrorCode.NETWORK -> error.cause.let {
            it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
                it is SSLHandshakeException
        }
        else -> false
    }

    private suspend fun <T> once(
        id: Int,
        attempt: Int,
        method: HttpMethod,
        path: String,
        query: Map<String, Any?>,
        body: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): ApiResult<T> {
        fun refuse(code: ErrorCode, status: Int, message: String): ApiResult<T> {
            log.refused(id, method.name, path, message)
            return localError(code, status, message)
        }
        if (isArchived()) return refuse(ErrorCode.APP_ARCHIVED, 410, "This app is retired; calls are stopped.")
        val url = buildUrl(path, query) ?: return refuse(ErrorCode.BAD_REQUEST, 0, "Invalid path: $path")
        val bytes = body?.let { CodesphereJson.encodeToString(JsonElement.serializer(), it).toByteArray() }
        if (bytes != null && bytes.size > MAX_BODY_BYTES) {
            return refuse(ErrorCode.PAYLOAD_TOO_LARGE, 413, "Body is ${bytes.size} bytes; the limit is $MAX_BODY_BYTES.")
        }
        val requestBody = when {
            bytes != null -> bytes.toRequestBody(JSON)
            method == HttpMethod.GET -> null
            else -> EMPTY_OBJECT.toByteArray().toRequestBody(JSON)
        }
        val request = Request.Builder().url(url).method(method.name, requestBody).apply {
            headers().forEach { (k, v) -> header(k, v) }
            token()?.let { header("Authorization", "Bearer $it") }
            header("Accept", "application/json")
        }.build()

        log.request(id, attempt, method.name, url, request.headers, bytes)
        val sentAt = System.currentTimeMillis()
        val response = try {
            client.newCall(request).await()
        } catch (e: IOException) {
            log.failure(id, method.name, url, System.currentTimeMillis() - sentAt, e)
            if (!log.enabled) logger.log(CodesphereLogger.Level.DEBUG, "${method.name} $path failed: ${e.javaClass.simpleName}", null)
            return ApiResult.Err(
                ApiError(ErrorCode.NETWORK, ErrorCode.NETWORK.wire, e.message ?: "Network error", 0, cause = e),
            )
        }
        val receivedAt = System.currentTimeMillis()
        return response.use { parse(it, deserializer, sentAt, receivedAt, id, method.name, url) }
    }

    private fun <T> parse(
        response: Response,
        deserializer: DeserializationStrategy<T>,
        sentAt: Long,
        receivedAt: Long,
        id: Int,
        method: String,
        url: HttpUrl,
    ): ApiResult<T> {
        val status = response.code
        val headerRequestId = response.header("X-Request-Id")
        val text = try {
            response.body.string()
        } catch (e: IOException) {
            log.failure(id, method, url, System.currentTimeMillis() - sentAt, e)
            return ApiResult.Err(
                ApiError(
                    ErrorCode.NETWORK, ErrorCode.NETWORK.wire, e.message ?: "Read failed", status,
                    requestId = headerRequestId, cause = e,
                ),
            )
        }
        if (log.enabled) {
            val requestId = runCatching {
                ((CodesphereJson.parseToJsonElement(text) as? JsonObject)?.get("meta") as? JsonObject).string("request_id")
            }.getOrNull() ?: headerRequestId
            log.response(id, method, url, status, receivedAt - sentAt, requestId, text)
        }
        val root = runCatching { CodesphereJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return ApiResult.Err(notAnEnvelope(status, headerRequestId))

        val metaJson = root["meta"] as? JsonObject
        val meta = ResponseMeta(
            requestId = metaJson.string("request_id") ?: headerRequestId,
            serverTimeMillis = Iso8601.parse(metaJson.string("server_time")),
        )
        clock.observe(meta.serverTimeMillis, sentAt, receivedAt)

        val errorJson = root["error"] as? JsonObject
        if (errorJson != null || status !in 200..299) {
            val error = errorJson?.let { toError(it, status, meta.requestId, response) }
                ?: notAnEnvelope(status, meta.requestId)
            when (error.code) {
                ErrorCode.APP_ARCHIVED -> onArchived()
                ErrorCode.AUTH_REQUIRED -> onAuthRequired()
                else -> Unit
            }
            return ApiResult.Err(error)
        }
        if (!root.containsKey("data")) return ApiResult.Err(notAnEnvelope(status, meta.requestId))
        val data = root["data"] ?: JsonNull
        return try {
            ApiResult.Ok(CodesphereJson.decodeFromJsonElement(deserializer, data), meta)
        } catch (e: IllegalArgumentException) { // SerializationException is an IllegalArgumentException
            logger.log(CodesphereLogger.Level.WARN, "response did not match the expected type", e)
            ApiResult.Err(
                ApiError(
                    ErrorCode.INVALID_RESPONSE, ErrorCode.INVALID_RESPONSE.wire, e.message ?: "Unexpected data",
                    status, requestId = meta.requestId, cause = e,
                ),
            )
        }
    }

    private fun toError(json: JsonObject, status: Int, requestId: String?, response: Response): ApiError {
        val raw = json.string("code").orEmpty()
        val details = (json["details"] as? JsonObject)?.mapValues { (_, value) ->
            when (value) {
                is JsonPrimitive -> listOfNotNull(value.contentOrNull)
                is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                else -> emptyList()
            }
        } ?: emptyMap()
        return ApiError(
            code = ErrorCode.from(raw, status),
            rawCode = raw.ifEmpty { "http_$status" },
            message = json.string("message").orEmpty(),
            status = status,
            details = details,
            requestId = requestId,
            retryAfterSeconds = response.header("Retry-After")?.trim()?.toLongOrNull(),
        )
    }

    private fun notAnEnvelope(status: Int, requestId: String?): ApiError {
        // A proxy or gateway page (Cloudflare 52x, an HTML 404): retry 5xx like our own 500.
        val code = if (status >= 500) ErrorCode.SERVER_ERROR else ErrorCode.INVALID_RESPONSE
        return ApiError(code, code.wire, "Not a Codesphere response (HTTP $status)", status, requestId = requestId)
    }

    private fun localError(code: ErrorCode, status: Int, message: String) =
        ApiResult.Err(ApiError(code, code.wire, message, status))

    private fun buildUrl(path: String, query: Map<String, Any?>): HttpUrl? {
        val relative = path.trim().trimStart('/')
        if (relative.isEmpty() || relative.contains("://") || relative.split('/').any { it == ".." }) return null
        val resolved = baseUrl.resolve(relative) ?: return null
        if (query.isEmpty()) return resolved
        return resolved.newBuilder().apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v.toString()) }
        }.build()
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, value, _ -> value.close() }
            }
        })
    }

    private fun JsonObject?.string(key: String): String? = (this?.get(key) as? JsonPrimitive)?.contentOrNull

    companion object {
        const val MAX_BODY_BYTES: Int = 256 * 1024
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val EMPTY_OBJECT = "{}"
    }
}
