package com.codesphere.sdk.internal

import kotlinx.serialization.json.Json

internal val CodesphereJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}
