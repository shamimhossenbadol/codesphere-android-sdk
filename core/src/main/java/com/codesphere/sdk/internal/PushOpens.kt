package com.codesphere.sdk.internal

import android.app.Activity
import android.content.Intent

internal data class PushOpen(
    val key: String,
    val notificationId: Long,
    val deepLink: String?,
) {
    companion object {
        const val EXTRA_ID = "notification_id"
        const val EXTRA_LINK = "deep_link"
        const val EXTRA_MESSAGE_ID = "google.message_id"

        fun from(extra: (String) -> String?): PushOpen? {
            val id = extra(EXTRA_ID)?.trim()?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            val key = extra(EXTRA_MESSAGE_ID)?.takeIf { it.isNotBlank() }?.replace('|', '_')?.take(200) ?: "n$id"
            return PushOpen(key, id, extra(EXTRA_LINK)?.trim()?.takeIf { it.isNotEmpty() })
        }
    }
}

internal class PushOpens(
    private val prefs: KeyValueStore,
    private val queue: AnalyticsQueue,
    private val links: LinkOpener,
    private val onOpened: () -> Unit,
) {
    private val lock = Any()

    fun handle(activity: Activity, intent: Intent?): Boolean {
        intent ?: return false
        val open = runCatching { PushOpen.from { intent.getStringExtra(it) } }.getOrNull() ?: return false
        intent.removeExtra(PushOpen.EXTRA_ID)
        intent.removeExtra(PushOpen.EXTRA_LINK)
        if (!record(open)) return false
        open.deepLink?.let { links.open(activity, it) }
        return true
    }

    fun handleOwnTap(activity: Activity, intent: Intent?): Boolean {
        val open = intent?.let { runCatching { PushOpen.from { key -> it.getStringExtra(key) } }.getOrNull() } ?: return false
        if (!record(open)) return false
        return open.deepLink?.let { links.open(activity, it) } ?: false
    }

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
