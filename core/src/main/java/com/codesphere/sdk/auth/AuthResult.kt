package com.codesphere.sdk.auth

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.launch.LaunchUser
import com.codesphere.sdk.launch.SignupField
import kotlinx.serialization.json.JsonObject

public sealed interface AuthResult {
    public data class SignedIn(val user: LaunchUser) : AuthResult

    public data class NeedsProfile(
        val fields: List<SignupField>,
        val missing: List<String>,
    ) : AuthResult

    public data class Failed(val error: ApiError) : AuthResult
}

public data class ProfileUpdate(
    val profile: JsonObject,
    val missingFields: List<String>,
)
