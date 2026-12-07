package com.codesphere.sdk.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.launch.Promotion
import kotlinx.coroutines.launch

/** Texts of [PromotionDialog]; `null` uses the built-in English / Bangla strings. */
public class PromotionTexts(
    public val open: String? = null,
    public val notNow: String? = null,
)

/**
 * Shows the launch promotion when the console offers one, with the soft dialog motion, and reports
 * shown / dismissed / clicked. Put it once near the root of your UI:
 *
 * ```kotlin
 * Box { App(); PromotionDialog() }
 * ```
 */
@Composable
public fun PromotionDialog(texts: PromotionTexts = PromotionTexts()) {
    if (!Codesphere.isInitialized) return
    val current by Codesphere.promotions.current.collectAsStateWithLifecycle()
    // Keep the last promotion drawn while the dialog animates out.
    var last by remember { mutableStateOf<Promotion?>(null) }
    val promotion = current ?: last ?: return
    SideEffect { last = promotion }
    val visible = current?.id == promotion.id

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(promotion.id, visible) { if (visible) Codesphere.promotions.markShown(promotion) }

    CodesphereDialog(visible = visible, onDismissRequest = { Codesphere.promotions.close(promotion) }) {
        promotion.imageUrl?.let { url ->
            RemoteImage(
                url = url,
                size = 440.dp,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(18.dp)),
            )
            Spacer(Modifier.height(18.dp))
        }
        Text(
            text = promotion.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        promotion.body?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { scope.launch { Codesphere.promotions.open(context, promotion) } },
            enabled = visible,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                promotion.ctaText?.takeIf { it.isNotBlank() } ?: texts.open ?: stringResource(R.string.cs_promo_open),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = { Codesphere.promotions.dismiss(promotion) },
            enabled = visible,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(texts.notNow ?: stringResource(R.string.cs_promo_not_now), style = MaterialTheme.typography.labelLarge) }
    }
}
