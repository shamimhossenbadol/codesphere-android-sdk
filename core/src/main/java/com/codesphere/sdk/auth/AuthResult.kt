package com.codesphere.sdk.auth

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.launch.LaunchUser
import com.codesphere.sdk.launch.SignupField
import kotlinx.serialization.json.JsonObject
import java.util.Objects

public sealed interface AuthResult {
    public class SignedIn internal constructor(public val user: LaunchUser) : AuthResult {
        override fun equals(other: Any?): Boolean = other is SignedIn && user == other.user

        override fun hashCode(): Int = user.hashCode()

        override fun toString(): String = "SignedIn($user)"
    }

    public class NeedsProfile internal constructor(
        public val fields: List<SignupField>,
        public val missing: List<String>,
    ) : AuthResult {
        override fun equals(other: Any?): Boolean = other is NeedsProfile && fields == other.fields && missing == other.missing

        override fun hashCode(): Int = Objects.hash(fields, missing)

        override fun toString(): String = "NeedsProfile(fields=$fields, missing=$missing)"
    }

    public class Failed internal constructor(public val error: ApiError) : AuthResult {
        override fun equals(other: Any?): Boolean = other is Failed && error === other.error

        override fun hashCode(): Int = error.hashCode()

        override fun toString(): String = "Failed($error)"
    }
}

public class ProfileUpdate internal constructor(
    public val profile: JsonObject,
    public val missingFields: List<String>,
) {
    override fun equals(other: Any?): Boolean = other is ProfileUpdate && profile == other.profile && missingFields == other.missingFields

    override fun hashCode(): Int = Objects.hash(profile, missingFields)

    override fun toString(): String = "ProfileUpdate(profile=$profile, missingFields=$missingFields)"
}
