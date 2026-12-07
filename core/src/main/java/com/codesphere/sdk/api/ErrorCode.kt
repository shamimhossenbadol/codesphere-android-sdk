package com.codesphere.sdk.api

/**
 * The console's stable error codes (docs/API.md → Errors). Branch on these, never on the HTTP status.
 *
 * [NETWORK] and [INVALID_RESPONSE] are produced on the phone: no answer came back, or the answer was
 * not a Codesphere envelope (for example a proxy's HTML error page).
 */
public enum class ErrorCode(public val wire: String) {
    BAD_REQUEST("bad_request"),
    VALIDATION_FAILED("validation_failed"),
    PROFILE_INCOMPLETE("profile_incomplete"),
    APP_UNKNOWN("app_unknown"),
    APP_ARCHIVED("app_archived"),
    AUTH_REQUIRED("auth_required"),
    AUTH_INVALID("auth_invalid"),
    FORBIDDEN("forbidden"),
    NOT_FOUND("not_found"),
    METHOD_NOT_ALLOWED("method_not_allowed"),
    CONFLICT("conflict"),
    PAYLOAD_TOO_LARGE("payload_too_large"),
    RATE_LIMITED("rate_limited"),
    SERVER_ERROR("server_error"),
    SERVICE_UNAVAILABLE("service_unavailable"),

    /** A code this SDK version does not know, with a 4xx status: handle like a client error. */
    UNKNOWN("unknown"),
    NETWORK("network"),
    INVALID_RESPONSE("invalid_response"),
    ;

    /** True when the same request may succeed later: network failures, 500 and 503. */
    public val isRetryable: Boolean
        get() = this == NETWORK || this == SERVER_ERROR || this == SERVICE_UNAVAILABLE

    public companion object {
        private val byWire = entries.associateBy { it.wire }

        /** Maps a wire code; an unknown code falls back to its HTTP status class (ADR-027). */
        public fun from(wire: String?, status: Int): ErrorCode {
            byWire[wire]?.let { if (it != NETWORK && it != INVALID_RESPONSE && it != UNKNOWN) return it }
            return when {
                status == 429 -> RATE_LIMITED
                status == 503 -> SERVICE_UNAVAILABLE
                status >= 500 -> SERVER_ERROR
                status == 401 -> AUTH_REQUIRED
                else -> UNKNOWN
            }
        }
    }
}
