package com.codesphere.sdk.promo

import android.content.Context
import com.codesphere.sdk.internal.EngagementQueue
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

public class CodespherePromotions internal constructor(
    private val queue: EngagementQueue,
    private val prefs: KeyValueStore,
    private val links: StoreLinks,
    launchState: StateFlow<LaunchState>,
    scope: CoroutineScope,
    private val sdkVersion: String,
) {
    private val lock = Any()
    private var offered: Promotion? = null
    private var lastPayload: LaunchPayload? = null
    private var shownThisLaunch = false
    private var handled = false

    private val _current = MutableStateFlow<Promotion?>(null)

    public val current: StateFlow<Promotion?> = _current.asStateFlow()

    init {
        scope.launch {
            launchState.collect { state ->
                val ready = state as? LaunchState.Ready ?: return@collect
                if (ready.fromCache) return@collect
                synchronized(lock) {
                    if (ready.payload === lastPayload) return@collect
                    lastPayload = ready.payload
                    val allowed = ready.payload.sdk.features(sdkVersion).promotions
                    offered = ready.payload.promotion?.takeUnless { !allowed || it.id in dismissedIds() }
                    shownThisLaunch = false
                    handled = false
                    _current.value = offered
                }
            }
        }
    }

    public fun markShown(promotion: Promotion) {
        synchronized(lock) {
            if (promotion.id != offered?.id || shownThisLaunch) return
            shownThisLaunch = true
        }
        queue.addPromotionShown(promotion.id)
    }

    public fun dismiss(promotion: Promotion) {
        markShown(promotion)
        queue.addPromotionDismissed(promotion.id)
        synchronized(lock) {
            val ids = (dismissedIds() + promotion.id).distinct().takeLast(MAX_DISMISSED)
            prefs.putString(KEY_DISMISSED, ids.joinToString(","))
        }
        hide(promotion)
    }

    public suspend fun open(context: Context, promotion: Promotion): Boolean {
        markShown(promotion)
        hide(promotion)
        return links.open(context, promotion.ctaUrl)
    }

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
