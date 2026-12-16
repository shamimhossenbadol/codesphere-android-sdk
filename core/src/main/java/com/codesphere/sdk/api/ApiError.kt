package com.codesphere.sdk.api

public class ApiError internal constructor(
    public val code: ErrorCode,
    public val rawCode: String,
    public val message: String,
    public val status: Int,
    public val details: Map<String, List<String>> = emptyMap(),
    public val requestId: String? = null,
    public val retryAfterSeconds: Long? = null,
    public val cause: Throwable? = null,
) {
    public fun fieldError(path: String): String? = details[path]?.firstOrNull()

    internal val isRetryable: Boolean
        get() = when (code) {
            ErrorCode.NETWORK, ErrorCode.SERVER_ERROR, ErrorCode.SERVICE_UNAVAILABLE -> true
            ErrorCode.UNKNOWN -> status >= 500
            else -> false
        }

    internal val isRateLimited: Boolean get() = code == ErrorCode.RATE_LIMITED || status == 429

    internal val isUnavailable: Boolean get() = code == ErrorCode.SERVICE_UNAVAILABLE || status == 503

    override fun toString(): String =
        "ApiError(code=$rawCode, status=$status, message=$message" +
            (if (details.isNotEmpty()) ", details=$details" else "") +
            (requestId?.let { ", requestId=$it" } ?: "") + ")"

    internal companion object {
        fun local(code: ErrorCode, message: String, status: Int = 0): ApiError = ApiError(code, code.wire, message, status)

        val notInitialized: ApiError
            get() = local(ErrorCode.NOT_INITIALIZED, "Codesphere is not initialized. Call Codesphere.init(context, config) in Application.onCreate().")
    }
}
