package com.codesphere.sdk.push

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
        const val EXTRA_FROM = "from"
        const val EXTRA_SECRET = "codesphere_open_secret"

        fun fromData(data: (String) -> String?, messageId: String?): PushOpen? {
            val id = data(EXTRA_ID)?.trim()?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            val key = messageId?.takeIf { it.isNotBlank() }?.replace('|', '_')?.take(200) ?: "n$id"
            return PushOpen(key, id, data(EXTRA_LINK)?.trim()?.takeIf { it.isNotEmpty() })
        }

        fun fromFcmIntent(extra: (String) -> String?): PushOpen? {
            val messageId = extra(EXTRA_MESSAGE_ID)?.takeIf { it.isNotBlank() } ?: return null
            extra(EXTRA_FROM)?.takeIf { it.isNotBlank() } ?: return null
            return fromData(extra, messageId)
        }

        fun fromOwnIntent(extra: (String) -> String?, secret: String): PushOpen? {
            val given = extra(EXTRA_SECRET) ?: return null
            if (!constantTimeEquals(given, secret)) return null
            return fromData(extra, extra(EXTRA_MESSAGE_ID))
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
            return diff == 0
        }
    }
}

internal interface PushPrefs {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

internal class PushOpens(
    private val prefs: PushPrefs,
    private val secret: () -> String,
    private val openLink: (Activity, String) -> Boolean,
    private val onOpened: (Long) -> Unit,
) {
    private val lock = Any()
    private val countedEarly = mutableSetOf<String>()

    fun countEarly(extra: (String) -> String?) {
        val open = PushOpen.fromFcmIntent(extra) ?: return
        if (record(open)) synchronized(lock) { countedEarly += open.key }
    }

    fun claim(open: PushOpen): Boolean = synchronized(lock) { countedEarly.remove(open.key) } || record(open)

    fun handle(activity: Activity, intent: Intent?): Boolean {
        intent ?: return false
        val open = runCatching { PushOpen.fromFcmIntent { intent.getStringExtra(it) } }.getOrNull() ?: return false
        intent.removeExtra(PushOpen.EXTRA_ID)
        intent.removeExtra(PushOpen.EXTRA_LINK)
        if (!claim(open)) return false
        open.deepLink?.let { openLink(activity, it) }
        return true
    }

    fun handleOwnTap(activity: Activity, intent: Intent?): Boolean {
        val open = intent?.let { runCatching { PushOpen.fromOwnIntent({ key -> it.getStringExtra(key) }, secret()) }.getOrNull() }
            ?: return false
        if (!record(open)) return false
        return open.deepLink?.let { openLink(activity, it) } ?: false
    }

    fun record(open: PushOpen): Boolean {
        synchronized(lock) {
            val seen = prefs.getString(KEY_HANDLED)?.split(SEPARATOR)?.filter { it.isNotEmpty() }.orEmpty()
            if (open.key in seen) return false
            prefs.putString(KEY_HANDLED, (seen + open.key).takeLast(REMEMBERED).joinToString(SEPARATOR))
        }
        onOpened(open.notificationId)
        return true
    }

    private companion object {
        const val KEY_HANDLED = "push_opened_keys"
        const val SEPARATOR = "|"
        const val REMEMBERED = 30
    }
}
