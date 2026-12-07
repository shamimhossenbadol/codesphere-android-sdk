package com.codesphere.sdk.internal

import android.app.Activity
import android.content.Intent

/** A tapped Codesphere push, read from the intent that opened the app. */
internal data class PushOpen(
    /** Dedupe key: FCM's message id, else the notification id. */
    val key: String,
    val notificationId: Long,
    val deepLink: String?,
) {
    companion object {
        const val EXTRA_ID = "notification_id"
        const val EXTRA_LINK = "deep_link"
        const val EXTRA_MESSAGE_ID = "google.message_id"

        /**
         * FCM puts the push's `data` into the launch intent's extras when the system shows it (app in
         * the background); the SDK does the same for notifications it shows itself.
         */
        fun from(extra: (String) -> String?): PushOpen? {
            val id = extra(EXTRA_ID)?.trim()?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            val key = extra(EXTRA_MESSAGE_ID)?.takeIf { it.isNotBlank() }?.replace('|', '_')?.take(200) ?: "n$id"
            return PushOpen(key, id, extra(EXTRA_LINK)?.trim()?.takeIf { it.isNotEmpty() })
        }
    }
}

/**
 * Handles push taps: reports `notifications_opened` with the next launch and opens the deep link.
 * Each tap is handled once, even when the activity is recreated with the same intent.
 */
internal class PushOpens(
    private val prefs: KeyValueStore,
    private val queue: AnalyticsQueue,
    private val links: LinkOpener,
    private val onOpened: () -> Unit,
) {
    private val lock = Any()

    /** True when [intent] carried a Codesphere push that was handled now. */
    fun handle(activity: Activity, intent: Intent?): Boolean {
        intent ?: return false
        val open = runCatching { PushOpen.from { intent.getStringExtra(it) } }.getOrNull() ?: return false
        // Keep the app's own code (and a later resume) from seeing the same tap again.
        intent.removeExtra(PushOpen.EXTRA_ID)
        intent.removeExtra(PushOpen.EXTRA_LINK)
        if (!record(open)) return false
        open.deepLink?.let { links.open(activity, it) }
        return true
    }

    /** A tap on a notification the SDK showed itself ([PushOpenActivity]). True when a link was opened. */
    fun handleOwnTap(activity: Activity, intent: Intent?): Boolean {
        val open = intent?.let { runCatching { PushOpen.from { key -> it.getStringExtra(key) } }.getOrNull() } ?: return false
        if (!record(open)) return false
        return open.deepLink?.let { links.open(activity, it) } ?: false
    }

    /** Queues the open once per tap. False when this tap was already handled. */
    fun record(open: PushOpen): Boolean {
        synchronized(lock) {
            val seen = prefs.getString(KEY_HANDLED)?.split(SEPARATOR)?.filter { it.isNotEmpty() }.orEmpty()
            if (open.key in seen) return false
            prefs.putString(KEY_HANDLED, (seen + open.key).takeLast(REMEMBERED).joinToString(SEPARATOR))
        }
        queue.addOpened(open.notificationId)
        onOpened()
        return true
    }

    private companion object {
        const val KEY_HANDLED = "push_opened_keys"
        const val SEPARATOR = "|"
        const val REMEMBERED = 30
    }
}
