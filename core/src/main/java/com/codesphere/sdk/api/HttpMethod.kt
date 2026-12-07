package com.codesphere.sdk.api

public enum class HttpMethod(internal val idempotent: Boolean) {
    GET(true),
    POST(false),
    PUT(true),
    PATCH(false),
    DELETE(true),
}
