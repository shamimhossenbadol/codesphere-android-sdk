package com.codesphere.sdk.internal

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.core.net.toUri
import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Opens the console's click links (`/p/{id}/c`, `/d/{id}/c`): the SDK makes the request itself, which
 * counts the click, reads the redirect and opens the target directly (the Play Store app for store
 * links) instead of passing through the browser.
 */
internal class StoreLinks(
    client: OkHttpClient,
    private val logger: CodesphereLogger,
    private val appLinks: LinkOpener = DeepLinks(null, logger),
) {
    private val http = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(RESOLVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /** The redirect target of [clickUrl] (the click is counted), or null when the request failed. */
    suspend fun resolve(clickUrl: String): Resolved = withContext(Dispatchers.IO) {
        val url = clickUrl.trim().toHttpUrlOrNull() ?: return@withContext Resolved.Failed
        runCatching {
            http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                val location = response.header("Location")
                if (response.isRedirect && location != null) {
                    Resolved.Target(target(url, location))
                } else {
                    Resolved.Gone
                }
            }
        }.onFailure { logger.log(CodesphereLogger.Level.INFO, "click link not reached", it) }
            .getOrDefault(Resolved.Failed)
    }

    /**
     * Counts the click and opens its target. Offline, opens [clickUrl] in the browser (which counts it
     * when it loads) or, when [fallbackPackage] is known, its store page.
     */
    suspend fun open(context: Context, clickUrl: String?, fallbackPackage: String? = null): Boolean {
        val resolved = clickUrl?.let { resolve(it) } ?: Resolved.Failed
        return withContext(Dispatchers.Main.immediate) {
            when (resolved) {
                is Resolved.Target -> openTarget(context, resolved.url)
                Resolved.Failed -> fallbackPackage?.let { openStore(context, it) }
                    ?: clickUrl?.let { view(context, it) } ?: false
                Resolved.Gone -> fallbackPackage?.let { openStore(context, it) } ?: false
            }
        }
    }

    /** Opens the app when it is installed and visible to this one (package visibility rules apply). */
    fun launchIfInstalled(context: Context, packageName: String): Boolean {
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull() ?: return false
        return start(context, launch)
    }


    /**
     * Store links go to the Play Store. Anything else goes through [appLinks] like a notification's
     * deep link (the app's handler, then this app's VIEW filter, then web links outside).
     */
    internal fun openTarget(context: Context, url: String): Boolean {
        storePackage(url)?.let { return openStore(context, it) }
        val activity = context.findActivity()
        if (activity != null) return appLinks.open(activity, url)
        val opened = when (kind(url)) {
            Kind.EXTERNAL -> inApp(context, url) || view(context, url)
            Kind.IN_APP -> inApp(context, url)
            Kind.ROUTE -> false
        }
        if (!opened) logger.log(CodesphereLogger.Level.WARN, "nothing opens the promotion link: $url", null)
        return opened
    }

    private fun inApp(context: Context, url: String): Boolean {
        val uri = runCatching { url.toUri() }.getOrNull() ?: return false
        return start(context, Intent(Intent.ACTION_VIEW, uri).setPackage(context.packageName))
    }

    fun openStore(context: Context, packageName: String): Boolean {
        val market = Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri())
        return start(context, Intent(market).setPackage(PLAY_STORE)) ||
            start(context, market) ||
            view(context, "https://play.google.com/store/apps/details?id=$packageName")
    }

    private fun view(context: Context, url: String): Boolean {
        val uri = runCatching { url.toUri() }.getOrNull() ?: return false
        if (kind(url) != Kind.EXTERNAL) return false
        return start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        logger.log(CodesphereLogger.Level.WARN, "link refused by the system", e)
        false
    }

    sealed interface Resolved {
        data class Target(val url: String) : Resolved

        /** The server answered without a redirect (link no longer valid). */
        data object Gone : Resolved

        /** Network error: the click was not counted. */
        data object Failed : Resolved
    }

    /** EXTERNAL may leave the app (http, https, market); IN_APP has another scheme; ROUTE is a bare `/path`. */
    enum class Kind { EXTERNAL, IN_APP, ROUTE }

    companion object {
        const val PLAY_STORE = "com.android.vending"
        const val RESOLVE_TIMEOUT_SECONDS = 8L
        private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")
        private val EXTERNAL_SCHEMES = setOf("http", "https", "market")

        /** A Location starting with one `/` is an app route set in the console, kept as it is. */
        fun target(request: HttpUrl, location: String): String {
            val trimmed = location.trim()
            if (trimmed.startsWith("/") && !trimmed.startsWith("//")) return trimmed
            return request.resolve(trimmed)?.toString() ?: trimmed
        }

        fun kind(url: String): Kind {
            val scheme = SCHEME.find(url.trim())?.groupValues?.get(1)?.lowercase() ?: return Kind.ROUTE
            return if (scheme in EXTERNAL_SCHEMES) Kind.EXTERNAL else Kind.IN_APP
        }

        /** The package of a Play Store link (`play.google.com/store/apps/details?id=…`, `market://details?id=…`). */
        fun storePackage(url: String): String? {
            val http = url.toHttpUrlOrNull()
            val id = when {
                http != null && http.host == "play.google.com" && http.encodedPath.startsWith("/store/apps/details") ->
                    http.queryParameter("id")
                url.startsWith("market://details?") -> url.substringAfter("id=").substringBefore('&')
                else -> null
            }
            return id?.takeIf { PACKAGE.matches(it) }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}
