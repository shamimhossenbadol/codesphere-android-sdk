package com.codesphere.sdk.api

/**
 * A failed call. [message] is for logs, not for users; show your own text per [code].
 *
 * @property rawCode the code exactly as the server sent it (module APIs may add their own).
 * @property status HTTP status, or 0 when no response arrived.
 * @property details field path → messages, e.g. `profile.phone` → ["Enter a valid phone number."].
 * @property requestId quote it in bug reports; it is in the server log for every 500.
 * @property retryAfterSeconds from the `Retry-After` header on 429.
 */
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
    /** First message for a field, handy for form errors: `error.fieldError("password")`. */
    public fun fieldError(path: String): String? = details[path]?.firstOrNull()

    override fun toString(): String =
        "ApiError(code=$rawCode, status=$status, message=$message" +
            (if (details.isNotEmpty()) ", details=$details" else "") +
            (requestId?.let { ", requestId=$it" } ?: "") + ")"
}
