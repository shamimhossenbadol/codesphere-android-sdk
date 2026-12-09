package com.codesphere.sdk.api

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
    UNKNOWN("unknown"),
    NETWORK("network"),
    INVALID_RESPONSE("invalid_response"),
    ;

    public val isRetryable: Boolean
        get() = this == NETWORK || this == SERVER_ERROR || this == SERVICE_UNAVAILABLE

    public companion object {
        private val byWire = entries.associateBy { it.wire }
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
