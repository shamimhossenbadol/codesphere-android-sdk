package com.codesphere.sdk.auth

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.launch.LaunchUser
import com.codesphere.sdk.launch.SignupField
import kotlinx.serialization.json.JsonObject

/** Outcome of [CodesphereAuth.signUp] and [CodesphereAuth.logIn]. */
public sealed interface AuthResult {
    /** Signed in; the token is saved and every call now carries it. */
    public data class SignedIn(val user: LaunchUser) : AuthResult

    /**
     * The password is right, but this is the person's first sign-in to this app and it needs its own
     * sign-up fields. Show [fields] (all of the app's fields; [missing] are the required ones not given)
     * and call `logIn` again with `profile`.
     */
    public data class NeedsProfile(
        val fields: List<SignupField>,
        val missing: List<String>,
    ) : AuthResult

    /**
     * Not signed in. Common codes: `AUTH_INVALID` (wrong email or password), `CONFLICT` (email already
     * registered: log in instead), `VALIDATION_FAILED` (see `error.details`, `error.profileErrors`),
     * `FORBIDDEN` (blocked, or this app has no accounts), `RATE_LIMITED` (`error.retryAfterSeconds`).
     */
    public data class Failed(val error: ApiError) : AuthResult
}

/** Answer of [CodesphereAuth.updateProfile]: this app's profile after the change. */
public data class ProfileUpdate(
    val profile: JsonObject,
    val missingFields: List<String>,
)
