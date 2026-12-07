package com.codesphere.sdk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.launch.MoreApp
import kotlinx.coroutines.launch

/** Texts of the More apps pieces; `null` uses the built-in English / Bangla strings. */
public class MoreAppsTexts(
    public val title: String? = null,
    public val get: String? = null,
    public val open: String? = null,
)

/**
 * A horizontal strip of our other apps (icon and name); a tap opens the app or its store page.
 * Draws nothing while the console lists no apps. Set [showTitle] false to use your own heading.
 */
@Composable
public fun MoreAppsRow(
    modifier: Modifier = Modifier,
    texts: MoreAppsTexts = MoreAppsTexts(),
    showTitle: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    if (!Codesphere.isInitialized) return
    val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()
    if (apps.isEmpty()) return
    val open = rememberAppOpener()
    Column(modifier) {
        if (showTitle) Title(texts, Modifier.padding(contentPadding))
        LazyRow(contentPadding = contentPadding, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(apps, key = { _, app -> app.id }) { index, app ->
                Arrive(index = index, animate = true, modifier = Modifier.animateItem()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(76.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { open(app) }
                            .padding(vertical = 6.dp),
                    ) {
                        AppIcon(app, 60.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            app.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Our other apps as a list with a Get / Open button each. Not lazy: place it in your own scrolling
 * screen. Draws nothing while the console lists no apps.
 */
@Composable
public fun MoreAppsList(
    modifier: Modifier = Modifier,
    texts: MoreAppsTexts = MoreAppsTexts(),
    showTitle: Boolean = true,
) {
    if (!Codesphere.isInitialized) return
    val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()
    if (apps.isEmpty()) return
    val open = rememberAppOpener()
    Column(modifier) {
        if (showTitle) Title(texts, Modifier.padding(horizontal = 16.dp))
        apps.forEachIndexed { index, app ->
            Arrive(index = index, animate = true) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { open(app) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    AppIcon(app, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        app.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    FilledTonalButton(onClick = { open(app) }, shape = RoundedCornerShape(14.dp)) {
                        Text(
                            if (app.installed) texts.open ?: stringResource(R.string.cs_more_apps_open)
                            else texts.get ?: stringResource(R.string.cs_more_apps_get),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(texts: MoreAppsTexts, modifier: Modifier) {
    Text(
        texts.title ?: stringResource(R.string.cs_more_apps_title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = 10.dp),
    )
}

@Composable
private fun AppIcon(app: MoreApp, size: Dp) {
    RemoteImage(
        url = app.iconUrl,
        size = size,
        contentDescription = null,
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)),
    )
}

@Composable
private fun rememberAppOpener(): (MoreApp) -> Unit {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return { app -> scope.launch { Codesphere.moreApps.open(context, app) } }
}
