package com.codesphere.sdk.api

public enum class ErrorCode {
    BAD_REQUEST,
    VALIDATION_FAILED,
    PROFILE_INCOMPLETE,
    APP_UNKNOWN,
    APP_ARCHIVED,
    AUTH_REQUIRED,
    AUTH_INVALID,
    FORBIDDEN,
    NOT_FOUND,
    METHOD_NOT_ALLOWED,
    CONFLICT,
    PAYLOAD_TOO_LARGE,
    RATE_LIMITED,
    SERVER_ERROR,
    SERVICE_UNAVAILABLE,
    NETWORK,
    INVALID_RESPONSE,
    NOT_INITIALIZED,
    UNKNOWN,
    ;

    internal val wire: String get() = name.lowercase()

    internal companion object {
        private val LOCAL = setOf(NETWORK, INVALID_RESPONSE, NOT_INITIALIZED, UNKNOWN)
        private val byWire = entries.filter { it !in LOCAL }.associateBy { it.wire }

        fun from(wire: String?): ErrorCode = byWire[wire?.trim()] ?: UNKNOWN
    }
}
