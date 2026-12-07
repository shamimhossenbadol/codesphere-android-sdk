package com.codesphere.sdk.launch

import com.codesphere.sdk.api.ApiError

/** Where the launch call stands. Collect [com.codesphere.sdk.Codesphere.launch]. */
public sealed interface LaunchState {
    /** Nothing yet: no cached payload and the first call has not answered. */
    public data object Loading : LaunchState

    /**
     * A payload is available. [fromCache] is true while it is the last good payload from an earlier
     * launch (offline, or the call is still retrying); [lastError] says why a fresh one is missing.
     */
    public data class Ready(
        val payload: LaunchPayload,
        val fromCache: Boolean,
        val lastError: ApiError? = null,
    ) : LaunchState

    /** No payload at all and the call failed. The SDK keeps retrying when the error is retryable. */
    public data class Failed(val error: ApiError) : LaunchState
}

/** The payload, cached or fresh, or `null` while nothing is known. */
public val LaunchState.payloadOrNull: LaunchPayload?
    get() = (this as? LaunchState.Ready)?.payload
