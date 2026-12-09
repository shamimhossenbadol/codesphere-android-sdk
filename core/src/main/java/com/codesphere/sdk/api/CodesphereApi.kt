package com.codesphere.sdk.api

import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.HttpEngine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer

public class CodesphereApi internal constructor(
    private val engine: HttpEngine,
    private val defaultRetry: RetryPolicy,
) {
    public suspend inline fun <reified T> get(path: String, query: Map<String, Any?> = emptyMap()): ApiResult<T> =
        request(HttpMethod.GET, path, serializer<T>(), query = query)

    public suspend inline fun <reified T> post(path: String, body: JsonElement? = null): ApiResult<T> =
        request(HttpMethod.POST, path, serializer<T>(), body = body)

    public suspend inline fun <reified T> put(path: String, body: JsonElement? = null): ApiResult<T> =
        request(HttpMethod.PUT, path, serializer<T>(), body = body)

    public suspend inline fun <reified T> patch(path: String, body: JsonElement? = null): ApiResult<T> =
        request(HttpMethod.PATCH, path, serializer<T>(), body = body)

    public suspend inline fun <reified T> delete(path: String, body: JsonElement? = null): ApiResult<T> =
        request(HttpMethod.DELETE, path, serializer<T>(), body = body)

    public suspend fun <T> request(
        method: HttpMethod,
        path: String,
        deserializer: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        retry: RetryPolicy = defaultRetry,
        idempotent: Boolean = method.idempotent,
    ): ApiResult<T> = engine.execute(method, path, deserializer, query, body, retry, idempotent)

    public inline fun <reified B> body(value: B): JsonElement = encode(serializer<B>(), value)

    @PublishedApi
    internal fun <B> encode(serializer: kotlinx.serialization.SerializationStrategy<B>, value: B): JsonElement =
        CodesphereJson.encodeToJsonElement(serializer, value)
}
