package com.codesphere.sdk.api

import kotlin.math.min
import kotlin.random.Random

/**
 * How a call is retried (docs/API.md → Retries): only network failures, 500 and 503, with exponential
 * backoff and jitter; on 429 it waits `Retry-After` when that is at most [maxRetryAfterMillis].
 */
public class RetryPolicy(
    public val maxAttempts: Int = 3,
    public val baseDelayMillis: Long = 2_000,
    public val maxDelayMillis: Long = 300_000,
    public val maxRetryAfterMillis: Long = 30_000,
    private val random: Random = Random.Default,
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
        require(baseDelayMillis > 0 && maxDelayMillis >= baseDelayMillis) { "invalid delays" }
    }

    /** Delay before retry number [attempt] (0-based): base·2^attempt capped, then jitter in [d/2, d]. */
    public fun delayFor(attempt: Int): Long {
        val exp = if (attempt >= 30) maxDelayMillis else baseDelayMillis shl attempt
        val capped = min(maxDelayMillis, if (exp <= 0) maxDelayMillis else exp)
        val half = capped / 2
        return half + random.nextLong(capped - half + 1)
    }

    public companion object {
        /** One attempt, no retries. */
        public val None: RetryPolicy = RetryPolicy(maxAttempts = 1)

        /** Default for calls a person is waiting on: 3 attempts, short waits. */
        public val Interactive: RetryPolicy = RetryPolicy(maxAttempts = 3, maxDelayMillis = 8_000)
    }
}
