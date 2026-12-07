package com.codesphere.sdk

import android.util.Log

/** Receives the SDK's log lines. Tokens, passwords and API keys are never logged. */
public fun interface CodesphereLogger {
    public fun log(level: Level, message: String, error: Throwable?)

    public enum class Level { DEBUG, INFO, WARN, ERROR }

    public companion object {
        /** Logcat under the tag `Codesphere`. */
        public val Logcat: CodesphereLogger = CodesphereLogger { level, message, error ->
            when (level) {
                Level.DEBUG -> Log.d("Codesphere", message, error)
                Level.INFO -> Log.i("Codesphere", message, error)
                Level.WARN -> Log.w("Codesphere", message, error)
                Level.ERROR -> Log.e("Codesphere", message, error)
            }
        }

        /** Drops everything. */
        public val Silent: CodesphereLogger = CodesphereLogger { _, _, _ -> }
    }
}
