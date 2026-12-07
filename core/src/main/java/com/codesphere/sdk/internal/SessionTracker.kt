package com.codesphere.sdk.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Foreground sessions (docs/API.md → `sessions`). A session starts when the app comes to the
 * foreground and ends when it leaves; coming back within [RESUME_WINDOW_MILLIS] continues the same
 * session (a quick trip to another app is not a new visit). The open session is saved with a heartbeat,
 * so a session cut short by the system killing the app is still reported on the next start.
 */
internal class SessionTracker(
    private val prefs: KeyValueStore,
    private val queue: AnalyticsQueue,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val isEnabled: () -> Boolean,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private var heartbeat: Job? = null

    /** On process start: report a session the last process left open. */
    @Synchronized
    fun recover() {
        val open = read() ?: return
        // The previous process is gone: its session ended at its last sign of life.
        finish(open, open.lastActive)
    }

    @Synchronized
    fun onForeground() {
        val t = now()
        val open = read()
        when {
            open == null -> start(t)
            open.stoppedAt != null && t - open.stoppedAt <= RESUME_WINDOW_MILLIS -> save(open.copy(stoppedAt = null, lastActive = t))
            else -> {
                finish(open, open.stoppedAt ?: open.lastActive)
                start(t)
            }
        }
        startHeartbeat()
    }

    @Synchronized
    fun onBackground() {
        heartbeat?.cancel()
        heartbeat = null
        val open = read() ?: return
        val t = now()
        save(open.copy(stoppedAt = t, lastActive = t))
    }

    private fun start(t: Long) {
        if (!isEnabled()) {
            clear()
            return
        }
        save(Open(newId(), t, t, null))
    }

    private fun finish(open: Open, endedAt: Long) {
        clear()
        if (!isEnabled()) return
        val seconds = ((endedAt - open.startedAt) / 1_000).coerceAtMost(MAX_SECONDS.toLong()).toInt()
        if (seconds < 1) return
        queue.addSession(QueuedSession(open.id, Iso8601.format(open.startedAt), seconds))
    }

    private fun startHeartbeat() {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MILLIS)
                synchronized(this@SessionTracker) {
                    read()?.takeIf { it.stoppedAt == null }?.let { save(it.copy(lastActive = now())) }
                }
            }
        }
    }

    private data class Open(val id: String, val startedAt: Long, val lastActive: Long, val stoppedAt: Long?)

    private fun read(): Open? {
        val raw = prefs.getString(KEY) ?: return null
        val parts = raw.split('|')
        if (parts.size != 4) return null
        return Open(
            id = parts[0],
            startedAt = parts[1].toLongOrNull() ?: return null,
            lastActive = parts[2].toLongOrNull() ?: return null,
            stoppedAt = parts[3].toLongOrNull(),
        )
    }

    private fun save(open: Open) =
        prefs.putString(KEY, "${open.id}|${open.startedAt}|${open.lastActive}|${open.stoppedAt ?: ""}")

    private fun clear() = prefs.putString(KEY, null)

    companion object {
        const val RESUME_WINDOW_MILLIS: Long = 30_000
        const val HEARTBEAT_MILLIS: Long = 30_000
        const val MAX_SECONDS: Int = 86_400
        private const val KEY = "open_session"
    }
}
