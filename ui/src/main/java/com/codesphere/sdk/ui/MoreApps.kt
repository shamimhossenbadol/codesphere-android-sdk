package com.codesphere.sdk.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.launch.MoreApp
import kotlinx.coroutines.launch

private const val GRID_COLUMNS = 4

public class MoreAppsTexts(public val title: String? = null)

@Composable
public fun MoreAppsGrid(
    modifier: Modifier = Modifier,
    texts: MoreAppsTexts = MoreAppsTexts(),
    showTitle: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    if (!Codesphere.isInitialized) return
    val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()
    if (apps.isEmpty()) return
    val open = rememberAppOpener()
    Column(modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) Title(texts, Modifier)
        apps.chunked(GRID_COLUMNS).forEachIndexed { row, tiles ->
            Arrive(index = row, animate = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiles.forEach { app -> AppTile(app, Modifier.weight(1f)) { open(app) } }
                    repeat(GRID_COLUMNS - tiles.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Title(texts: MoreAppsTexts, modifier: Modifier) {
    Text(
        texts.title ?: sdkText(R.array.cs_more_apps_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun AppTile(app: MoreApp, modifier: Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        AppIcon(app, 56.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            app.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AppIcon(app: MoreApp, size: Dp) {
    RemoteImage(
        url = app.iconUrl,
        size = size,
        contentDescription = null,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(size * 0.24f)),
    )
}

@Composable
private fun rememberAppOpener(): (MoreApp) -> Unit {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return { app -> scope.launch { Codesphere.moreApps.open(context, app) } }
}
