package com.codesphere.sdk.internal

import kotlin.math.abs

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
