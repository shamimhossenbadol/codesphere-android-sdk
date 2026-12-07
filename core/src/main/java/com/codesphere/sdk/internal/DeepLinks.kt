package com.codesphere.sdk.internal

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import com.codesphere.sdk.CodesphereLogger

/** Opens a notification's deep link. */
internal fun interface LinkOpener {
    fun open(activity: Activity, link: String): Boolean
}

/**
 * The app's own handler first ([com.codesphere.sdk.push.PushConfig.onOpen]), then an activity of this
 * app with a matching `VIEW` filter, then (web and store links only) any app such as the browser.
 */
internal class DeepLinks(
    private val custom: ((Activity, String) -> Boolean)?,
    private val logger: CodesphereLogger,
) : LinkOpener {
    override fun open(activity: Activity, link: String): Boolean {
        val clean = link.trim()
        if (clean.isEmpty()) return false
        val handler = custom
        if (handler != null) {
            val handled = runCatching { handler(activity, clean) }
                .onFailure { logger.log(CodesphereLogger.Level.ERROR, "PushConfig.onOpen threw", it) }
                .getOrDefault(false)
            if (handled) return true
        }
        val uri = runCatching { clean.toUri() }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri == null || scheme.isNullOrEmpty()) {
            logger.log(CodesphereLogger.Level.WARN, "deep link ignored (no scheme): $clean", null)
            return false
        }
        val view = Intent(Intent.ACTION_VIEW, uri)
        if (start(activity, Intent(view).setPackage(activity.packageName))) return true
        if (scheme in EXTERNAL_SCHEMES && start(activity, view)) return true
        logger.log(CodesphereLogger.Level.WARN, "no activity opens the deep link: $clean", null)
        return false
    }

    private fun start(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        logger.log(CodesphereLogger.Level.WARN, "deep link refused by the system", e)
        false
    }

    private companion object {
        /** Links that may leave the app. Others (intent:, file:, content:, …) open only inside it. */
        val EXTERNAL_SCHEMES = setOf("http", "https", "market")
    }
}
