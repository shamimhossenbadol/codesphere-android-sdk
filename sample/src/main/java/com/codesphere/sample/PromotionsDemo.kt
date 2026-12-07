package com.codesphere.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.codesphere.sdk.ui.MoreAppsList
import com.codesphere.sdk.ui.MoreAppsRow

/** The ready-made More apps pieces (the promotion dialog sits at the root, see MainActivity). */
@Composable
internal fun PromotionsDemo() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MoreAppsRow(contentPadding = PaddingValues(0.dp))
        MoreAppsList()
    }
}
