package com.codesphere.sdk.internal

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.core.net.toUri
import com.codesphere.sdk.CodesphereLogger

internal fun interface LinkOpener {
    fun open(activity: Activity, link: String): Boolean
}

internal class DeepLinks(
    schemes: Set<String>,
    private val openWebInBrowser: Boolean,
    private val custom: ((Activity, String) -> Boolean)?,
    private val logger: CodesphereLogger,
) : LinkOpener {
    private val schemes = schemes.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    override fun open(activity: Activity, link: String): Boolean {
        val clean = link.trim()
        if (clean.isEmpty()) return false
        val handler = custom
        if (handler != null) {
            val handled = runCatching { handler(activity, clean) }
                .onFailure { logger.log(CodesphereLogger.Level.ERROR, "onOpenLink threw", it) }
                .getOrDefault(false)
            if (handled) return true
        }
        val scheme = schemeOf(clean)
        if (scheme == null || !isAllowed(scheme)) {
            logger.log(CodesphereLogger.Level.WARN, "link not opened: its scheme is not allowed ($clean)", null)
            return false
        }
        val uri = runCatching { clean.toUri() }.getOrNull()
        val view = Intent(Intent.ACTION_VIEW, uri).apply { addCategory(Intent.CATEGORY_BROWSABLE) }
        val inApp = Intent(view).apply { setPackage(activity.packageName) }
        val targets = query(activity, inApp)
        if (targets.isNotEmpty()) {
            if (targets.any { !it.isExported() }) {
                logger.log(CodesphereLogger.Level.WARN, "link not opened: it matches a non-exported activity ($clean)", null)
                return false
            }
            return start(activity, inApp)
        }
        if (scheme in WEB && openWebInBrowser) return start(activity, view)
        logger.log(CodesphereLogger.Level.WARN, "no activity of this app opens the link: $clean", null)
        return false
    }

    fun isAllowed(scheme: String): Boolean = scheme in WEB || scheme in schemes

    @SuppressLint("QueryPermissionsNeeded")
    private fun query(activity: Activity, intent: Intent): List<ResolveInfo> = runCatching {
        val pm = activity.packageManager
        if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }.getOrNull().orEmpty()

    private fun ResolveInfo.isExported(): Boolean = activityInfo?.exported == true

    private fun start(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        logger.log(CodesphereLogger.Level.WARN, "link refused by the system", e)
        false
    }

    internal companion object {
        val WEB: Set<String> = setOf("http", "https")
        private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")

        fun schemeOf(link: String): String? = SCHEME.find(link.trim())?.groupValues?.get(1)?.lowercase()
    }
}
