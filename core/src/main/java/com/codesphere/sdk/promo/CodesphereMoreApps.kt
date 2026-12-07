package com.codesphere.sdk.promo

import android.content.Context
import com.codesphere.sdk.internal.StoreLinks
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.MoreApp
import com.codesphere.sdk.launch.payloadOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * "More apps": the console's other active apps, best performing first. The list is cached on the
 * phone with its version and only downloaded again when it changes, so it is there offline too.
 */
public class CodesphereMoreApps internal constructor(
    private val links: StoreLinks,
    launchState: StateFlow<LaunchState>,
    scope: CoroutineScope,
) {
    /** The apps to list (empty until the first launch answer or while the console lists none). */
    public val apps: StateFlow<List<MoreApp>> = launchState
        .map { it.payloadOrNull?.moreApps?.items.orEmpty() }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Opens [app]: the app itself when it is installed and visible to this one, else its store page
     * (through the console's click link, so the tap is counted). Returns true when something opened.
     */
    public suspend fun open(context: Context, app: MoreApp): Boolean {
        if (app.installed && links.launchIfInstalled(context, app.packageName)) return true
        return links.open(context, app.storeUrl, fallbackPackage = app.packageName)
    }
}
