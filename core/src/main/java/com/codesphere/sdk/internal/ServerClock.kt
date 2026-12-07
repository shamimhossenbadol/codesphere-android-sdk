package com.codesphere.sdk.internal

import kotlin.math.abs

/**
 * Corrects a wrong phone clock from `meta.server_time`, so queued event times are right.
 * Offsets under 2 s are ignored (network time); the offset is rough on purpose.
 */
internal class ServerClock(private val deviceNow: () -> Long = System::currentTimeMillis) {
    @Volatile
    var offsetMillis: Long = 0L
        private set

    fun observe(serverTimeMillis: Long?, sentAtMillis: Long, receivedAtMillis: Long) {
        if (serverTimeMillis == null) return
        val midpoint = sentAtMillis + (receivedAtMillis - sentAtMillis) / 2
        val offset = serverTimeMillis - midpoint
        offsetMillis = if (abs(offset) < 2_000) 0L else offset
    }

    fun now(): Long = deviceNow() + offsetMillis
}
