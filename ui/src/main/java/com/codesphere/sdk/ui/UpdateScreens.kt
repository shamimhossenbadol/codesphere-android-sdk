package com.codesphere.sdk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

public class UpdateTexts(
    public val softTitle: String? = null,
    public val softBody: String? = null,
    public val forceTitle: String? = null,
    public val forceBody: String? = null,
    public val update: String? = null,
    public val later: String? = null,
    public val badge: String? = null,
)

@Composable
public fun SoftUpdateDialog(
    visible: Boolean,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    texts: UpdateTexts = UpdateTexts(),
) {
    CodesphereDialog(
        visible = visible,
        onDismissRequest = onLater,
        contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 16.dp),
    ) {
        SoftUpdateContent(onUpdate = onUpdate, onLater = onLater, texts = texts)
    }
}

@Composable
private fun SoftUpdateContent(onUpdate: () -> Unit, onLater: () -> Unit, texts: UpdateTexts) {
    val scheme = MaterialTheme.colorScheme
    Staggered(0) { Gem(R.drawable.cs_ic_update, 52.dp) }
    Spacer(Modifier.height(18.dp))
    Staggered(1) { Pill(texts.badge ?: stringResource(R.string.cs_update_badge)) }
    Spacer(Modifier.height(10.dp))
    Staggered(2) {
        Text(
            text = texts.softTitle ?: stringResource(R.string.cs_update_soft_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Spacer(Modifier.height(6.dp))
    Staggered(3) {
        Text(
            text = texts.softBody ?: stringResource(R.string.cs_update_soft_body),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Spacer(Modifier.height(24.dp))
    Staggered(4) {
        PressButton(
            text = texts.update ?: stringResource(R.string.cs_update_now),
            onClick = onUpdate,
            height = 48.dp,
            icon = R.drawable.cs_ic_update,
        )
    }
    Spacer(Modifier.height(4.dp))
    Staggered(5) { QuietButton(texts.later ?: stringResource(R.string.cs_update_later), onClick = onLater) }
}

@Composable
public fun ForceUpdateScreen(
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    texts: UpdateTexts = UpdateTexts(),
) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surface, contentColor = scheme.onSurface, modifier = modifier.fillMaxSize()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.widthIn(max = 400.dp),
            ) {
                Staggered(0) { Gem(R.drawable.cs_ic_update, 68.dp) }
                Spacer(Modifier.height(24.dp))
                Staggered(1) {
                    Text(
                        text = texts.forceTitle ?: stringResource(R.string.cs_update_force_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Staggered(2) {
                    Text(
                        text = texts.forceBody ?: stringResource(R.string.cs_update_force_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(32.dp))
                Staggered(3) {
                    PressButton(
                        text = texts.update ?: stringResource(R.string.cs_update_now),
                        onClick = onUpdate,
                        height = 50.dp,
                        icon = R.drawable.cs_ic_update,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun SoftUpdatePreview() {
    MaterialTheme {
        DialogCard(
            modifier = Modifier.padding(20.dp),
            contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 16.dp),
        ) { SoftUpdateContent(onUpdate = {}, onLater = {}, texts = UpdateTexts()) }
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun SoftUpdateDialogPreview() {
    MaterialTheme { SoftUpdateDialog(visible = true, onUpdate = {}, onLater = {}) }
}

@Preview(showBackground = true, widthDp = 380, heightDp = 720)
@Composable
private fun ForceUpdatePreview() {
    MaterialTheme { ForceUpdateScreen(onUpdate = {}) }
}
