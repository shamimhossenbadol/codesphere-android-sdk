package com.codesphere.sdk.prompt

import android.content.Context
import com.codesphere.sdk.InternalCodesphereApi
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.StoreLinks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

public enum class Prompt { REVIEW, DONATION }

public class CodespherePrompts internal constructor(
    private val prefs: KeyValueStore,
    private val links: StoreLinks,
    public val donation: StateFlow<DonationConfig?>,
    private val track: (name: String, props: Map<String, Any?>) -> Unit,
) {
    private val _current = MutableStateFlow<Prompt?>(null)

    public val current: StateFlow<Prompt?> = _current.asStateFlow()

    @InternalCodesphereApi
    @Volatile
    public var hasAsked: Boolean = false
        private set

    public fun showDonation(source: String = "app"): Boolean {
        if (donation.value == null || !_current.compareAndSet(null, Prompt.DONATION)) return false
        track("donation_opened", mapOf("source" to source))
        return true
    }

    public fun openReview(context: Context): Boolean {
        markReviewed()
        close()
        track("review_opened", emptyMap())
        return links.openStore(context, context.packageName)
    }

    public fun markReviewed() {
        prefs.putString(KEY_REVIEWED, "1")
    }

    public fun close() {
        _current.value = null
    }

    @OptIn(InternalCodesphereApi::class)
    internal fun onAppOpened() {
        val opens = (prefs.getString(KEY_OPENS)?.toIntOrNull() ?: 0) + 1
        prefs.putString(KEY_OPENS, opens.toString())
        hasAsked = when (opens % OPENS_PER_ROUND) {
            0 -> showDonation(source = "automatic")
            OPENS_BEFORE_REVIEW -> prefs.getString(KEY_REVIEWED) == null && _current.compareAndSet(null, Prompt.REVIEW)
            else -> false
        }
    }

    private companion object {
        const val KEY_OPENS = "prompt_opens"
        const val KEY_REVIEWED = "prompt_reviewed"
        const val OPENS_BEFORE_REVIEW = 3
        const val OPENS_PER_ROUND = 6
    }
}
