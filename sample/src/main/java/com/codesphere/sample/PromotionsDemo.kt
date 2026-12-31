package com.codesphere.sample

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.ui.MoreAppsGrid

@Composable
internal fun PromotionsDemo() {
    val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()
    if (apps.isEmpty()) return
    Panel(R.drawable.ic_grid, "More apps", badge = "${apps.size}") {
        MoreAppsGrid(showTitle = false, contentPadding = PaddingValues(0.dp))
    }
}
