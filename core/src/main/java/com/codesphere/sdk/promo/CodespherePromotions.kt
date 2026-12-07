package com.codesphere.sdk.promo

import android.content.Context
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.StoreLinks
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.Promotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The launch promotion (docs/API.md → bootstrap): at most one per launch, chosen by the console. Show
 * it as a dialog while [current] is not null, then call [markShown], and [dismiss] on "Not now" or
 * [open] on the button. Reports ride on the next launch call.
 *
 * Only a promotion from a fresh launch answer is offered (never one from the offline cache), and once
 * the person acted on it, it stays hidden until a later launch offers it again.
 */
public class CodespherePromotions internal constructor(
    private val queue: AnalyticsQueue,
    private val prefs: KeyValueStore,
    private val links: StoreLinks,
    launchState: StateFlow<LaunchState>,
    scope: CoroutineScope,
) {
    private val lock = Any()
    private var offered: Promotion? = null
    private var lastPayload: LaunchPayload? = null
    private var shownThisLaunch = false
    private var handled = false

    private val _current = MutableStateFlow<Promotion?>(null)

    /** The promotion to show now, or null. */
    public val current: StateFlow<Promotion?> = _current.asStateFlow()

    init {
        scope.launch {
            launchState.collect { state ->
                val ready = state as? LaunchState.Ready ?: return@collect
                if (ready.fromCache) return@collect
                synchronized(lock) {
                    if (ready.payload === lastPayload) return@collect
                    lastPayload = ready.payload
                    offered = ready.payload.promotion?.takeUnless { it.id in dismissedIds() }
                    shownThisLaunch = false
                    handled = false
                    _current.value = offered
                }
            }
        }
    }

    /** The promotion is on screen: counted once per launch (call it when your dialog appears). */
    public fun markShown(promotion: Promotion) {
        synchronized(lock) {
            if (promotion.id != offered?.id || shownThisLaunch) return
            shownThisLaunch = true
        }
        queue.addPromotionShown(promotion.id)
    }

    /** "Not now": hides it; the console never offers it to this phone again. */
    public fun dismiss(promotion: Promotion) {
        markShown(promotion)
        queue.addPromotionDismissed(promotion.id)
        synchronized(lock) {
            val ids = (dismissedIds() + promotion.id).distinct().takeLast(MAX_DISMISSED)
            prefs.putString(KEY_DISMISSED, ids.joinToString(","))
        }
        hide(promotion)
    }

    /**
     * The button: counts the click, then opens the target (the Play Store app for store links).
     * Hides the promotion. Returns true when something was opened.
     */
    public suspend fun open(context: Context, promotion: Promotion): Boolean {
        markShown(promotion)
        hide(promotion)
        return links.open(context, promotion.ctaUrl)
    }

    /** Closes it without "Not now" (e.g. the dialog was cancelled): it may come back on a later launch. */
    public fun close(promotion: Promotion) {
        markShown(promotion)
        hide(promotion)
    }

    private fun hide(promotion: Promotion) {
        synchronized(lock) {
            if (promotion.id != offered?.id || handled) return
            handled = true
            _current.value = null
        }
    }

    private fun dismissedIds(): List<Long> =
        prefs.getString(KEY_DISMISSED)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()

    private companion object {
        const val KEY_DISMISSED = "promotions_dismissed"
        const val MAX_DISMISSED = 50
    }
}
