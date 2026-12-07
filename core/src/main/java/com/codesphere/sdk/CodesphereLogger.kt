package com.codesphere.sdk

import android.util.Log

/** Receives the SDK's log lines. Tokens, passwords and API keys are never logged. */
public fun interface CodesphereLogger {
    public fun log(level: Level, message: String, error: Throwable?)

    public enum class Level { DEBUG, INFO, WARN, ERROR }

    public companion object {
        /** Logcat entries are cut at about 4 KB: longer messages are split at line breaks. */
        private const val MAX_CHUNK = 3_800
        private const val TAG = "Codesphere"

        /** Logcat under the tag `Codesphere` (filter with `tag:Codesphere`). */
        public val Logcat: CodesphereLogger = CodesphereLogger { level, message, error ->
            val chunks = chunk(message)
            chunks.forEachIndexed { i, text ->
                val throwable = if (i == chunks.lastIndex) error else null
                when (level) {
                    Level.DEBUG -> Log.d(TAG, text, throwable)
                    Level.INFO -> Log.i(TAG, text, throwable)
                    Level.WARN -> Log.w(TAG, text, throwable)
                    Level.ERROR -> Log.e(TAG, text, throwable)
                }
            }
        }

        /** Drops everything. */
        public val Silent: CodesphereLogger = CodesphereLogger { _, _, _ -> }

        internal fun chunk(message: String): List<String> {
            if (message.length <= MAX_CHUNK) return listOf(message)
            val out = mutableListOf<String>()
            val current = StringBuilder()
            for (line in message.lineSequence()) {
                var rest = line
                while (rest.length > MAX_CHUNK) {
                    if (current.isNotEmpty()) out += current.toString().also { current.clear() }
                    out += rest.take(MAX_CHUNK)
                    rest = rest.drop(MAX_CHUNK)
                }
                if (current.length + rest.length + 1 > MAX_CHUNK) out += current.toString().also { current.clear() }
                if (current.isNotEmpty()) current.append('\n')
                current.append(rest)
            }
            if (current.isNotEmpty()) out += current.toString()
            return out
        }
    }
}
