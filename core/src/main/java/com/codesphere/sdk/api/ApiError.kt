package com.codesphere.sdk.api

public class ApiError(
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

    override fun toString(): String =
        "ApiError(code=$rawCode, status=$status, message=$message" +
            (if (details.isNotEmpty()) ", details=$details" else "") +
            (requestId?.let { ", requestId=$it" } ?: "") + ")"
}
