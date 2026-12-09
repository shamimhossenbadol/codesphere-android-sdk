package com.codesphere.sdk.api

public class ResponseMeta(
    public val requestId: String?,
    public val serverTimeMillis: Long?,
)

public sealed interface ApiResult<out T> {
    public class Ok<out T>(public val data: T, public val meta: ResponseMeta) : ApiResult<T> {
        override fun toString(): String = "Ok($data)"
    }

    public class Err(public val error: ApiError) : ApiResult<Nothing> {
        override fun toString(): String = "Err($error)"
    }
}

public val ApiResult<*>.isOk: Boolean get() = this is ApiResult.Ok

public fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Ok)?.data

public fun ApiResult<*>.errorOrNull(): ApiError? = (this as? ApiResult.Err)?.error

public fun <T> ApiResult<T>.getOrThrow(): T = when (this) {
    is ApiResult.Ok -> data
    is ApiResult.Err -> throw ApiException(error)
}

public inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(data), meta)
    is ApiResult.Err -> this
}

public inline fun <T> ApiResult<T>.onSuccess(action: (T) -> Unit): ApiResult<T> {
    if (this is ApiResult.Ok) action(data)
    return this
}

public inline fun <T> ApiResult<T>.onFailure(action: (ApiError) -> Unit): ApiResult<T> {
    if (this is ApiResult.Err) action(error)
    return this
}

public inline fun <T, R> ApiResult<T>.fold(onSuccess: (T) -> R, onFailure: (ApiError) -> R): R = when (this) {
    is ApiResult.Ok -> onSuccess(data)
    is ApiResult.Err -> onFailure(error)
}

public class ApiException(public val error: ApiError) : RuntimeException(error.toString(), error.cause)
