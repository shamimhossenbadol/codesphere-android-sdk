package com.codesphere.sdk.api

import kotlin.math.min
import kotlin.random.Random

public class RetryPolicy(
    public val maxAttempts: Int = 3,
    public val baseDelayMillis: Long = 2_000,
    public val maxDelayMillis: Long = 300_000,
    public val maxRetryAfterMillis: Long = 30_000,
    private val random: Random = Random.Default,
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
        require(baseDelayMillis in 1..maxDelayMillis) { "invalid delays" }
    }

    public fun delayFor(attempt: Int): Long {
        val exp = if (attempt >= 30) maxDelayMillis else baseDelayMillis shl attempt
        val capped = min(maxDelayMillis, if (exp <= 0) maxDelayMillis else exp)
        val half = capped / 2
        return half + random.nextLong(capped - half + 1)
    }

    public companion object {
        public val None: RetryPolicy = RetryPolicy(maxAttempts = 1)
        public val Interactive: RetryPolicy = RetryPolicy(maxAttempts = 3, maxDelayMillis = 8_000)
    }
}
