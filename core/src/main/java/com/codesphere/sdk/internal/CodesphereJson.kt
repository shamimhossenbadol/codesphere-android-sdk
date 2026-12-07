package com.codesphere.sdk.internal

import kotlinx.serialization.json.Json

/** Lenient on input as the contract requires: unknown fields are ignored, bad enum values fall back. */
internal val CodesphereJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}
