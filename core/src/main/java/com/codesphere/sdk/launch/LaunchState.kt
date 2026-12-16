package com.codesphere.sdk.launch

import com.codesphere.sdk.api.ApiError
import java.util.Objects

public sealed interface LaunchState {
    public object Loading : LaunchState {
        override fun toString(): String = "Loading"
    }

    public class Ready internal constructor(
        public val payload: LaunchPayload,
        public val fromCache: Boolean,
        public val lastError: ApiError? = null,
    ) : LaunchState {
        override fun equals(other: Any?): Boolean = other is Ready &&
            payload == other.payload && fromCache == other.fromCache && lastError === other.lastError

        override fun hashCode(): Int = Objects.hash(payload, fromCache, lastError)

        override fun toString(): String = "Ready(fromCache=$fromCache, lastError=$lastError, payload=$payload)"
    }

    public class Failed internal constructor(public val error: ApiError) : LaunchState {
        override fun equals(other: Any?): Boolean = other is Failed && error === other.error

        override fun hashCode(): Int = error.hashCode()

        override fun toString(): String = "Failed($error)"
    }
}

public val LaunchState.payloadOrNull: LaunchPayload?
    get() = (this as? LaunchState.Ready)?.payload
