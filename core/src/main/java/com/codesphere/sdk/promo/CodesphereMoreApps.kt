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

public class CodesphereMoreApps internal constructor(
    private val links: StoreLinks,
    launchState: StateFlow<LaunchState>,
    scope: CoroutineScope,
) {
    public val apps: StateFlow<List<MoreApp>> = launchState
        .map { it.payloadOrNull?.moreApps?.items.orEmpty() }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    public suspend fun open(context: Context, app: MoreApp): Boolean {
        if (app.installed && links.launchIfInstalled(context, app.packageName)) return true
        return links.open(context, app.storeUrl, fallbackPackage = app.packageName)
    }
}
