package com.codesphere.sdk.launch

import com.codesphere.sdk.api.ApiError

public sealed interface LaunchState {
    public data object Loading : LaunchState

    public data class Ready(
        val payload: LaunchPayload,
        val fromCache: Boolean,
        val lastError: ApiError? = null,
    ) : LaunchState

    public data class Failed(val error: ApiError) : LaunchState
}

public val LaunchState.payloadOrNull: LaunchPayload?
    get() = (this as? LaunchState.Ready)?.payload
