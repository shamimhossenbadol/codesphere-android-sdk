@file:OptIn(InternalCodesphereApi::class)

package com.codesphere.sdk.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.InternalCodesphereApi
import com.codesphere.sdk.launch.Promotion
import kotlinx.coroutines.launch

public class PromotionTexts(
    public val open: String? = null,
    public val notNow: String? = null,
    public val badge: String? = null,
    public val close: String? = null,
)

@Composable
public fun PromotionDialog(texts: PromotionTexts = PromotionTexts()) {
    if (!Codesphere.isInitialized) return
    val current by Codesphere.promotions.current.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf<Promotion?>(null) }
    val promotion = current ?: last ?: return
    SideEffect { last = promotion }
    val prompt by Codesphere.prompts.current.collectAsStateWithLifecycle()
    val visible = current?.id == promotion.id && prompt == null && !Codesphere.prompts.hasAsked

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(promotion.id, visible) { if (visible) Codesphere.promotions.markShown(promotion) }

    CodesphereDialog(
        visible = visible,
        onDismissRequest = { Codesphere.promotions.close(promotion) },
        contentPadding = PaddingValues(0.dp),
    ) {
        PromotionContent(
            card = PromoCard(promotion.title, promotion.body, promotion.imageUrl, promotion.ctaText),
            texts = texts,
            enabled = visible,
            onClose = { Codesphere.promotions.close(promotion) },
            onOpen = { scope.launch { Codesphere.promotions.open(context, promotion) } },
            onNotNow = { Codesphere.promotions.dismiss(promotion) },
        )
    }
}

private class PromoCard(val title: String, val body: String?, val imageUrl: String?, val ctaText: String?)

@Composable
private fun PromotionContent(
    card: PromoCard,
    texts: PromotionTexts,
    enabled: Boolean,
    onClose: () -> Unit,
    onOpen: () -> Unit,
    onNotNow: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val imageUrl = card.imageUrl?.takeIf { it.isNotBlank() }
    val closeLabel = texts.close ?: sdkText(R.array.cs_promo_close)
    if (imageUrl != null) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clipToBounds()) {
            RemoteImage(url = imageUrl, size = 420.dp, settle = true, modifier = Modifier.fillMaxSize())
            CloseButton(onImage = true, label = closeLabel, enabled = enabled, onClick = onClose)
        }
    } else {
        Box(Modifier.fillMaxWidth().padding(start = 24.dp, top = 24.dp, end = 12.dp)) {
            Staggered(0) { Gem(R.drawable.cs_ic_sparkle, 52.dp) }
            CloseButton(onImage = false, label = closeLabel, enabled = enabled, onClick = onClose)
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 16.dp)) {
        Staggered(1) { Pill(texts.badge ?: sdkText(R.array.cs_promo_badge)) }
        Spacer(Modifier.height(10.dp))
        Staggered(2) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        card.body?.takeIf { it.isNotBlank() }?.let { body ->
            Spacer(Modifier.height(6.dp))
            Staggered(3) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Staggered(4) {
            PressButton(
                text = card.ctaText?.takeIf { it.isNotBlank() } ?: texts.open ?: sdkText(R.array.cs_promo_open),
                onClick = onOpen,
                height = 48.dp,
                enabled = enabled,
            )
        }
        Spacer(Modifier.height(4.dp))
        Staggered(5) {
            QuietButton(texts.notNow ?: sdkText(R.array.cs_promo_not_now), onClick = onNotNow, enabled = enabled)
        }
    }
}

@Composable
private fun BoxScope.CloseButton(onImage: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (onImage) Color.Black.copy(alpha = 0.5f) else scheme.surfaceContainerHigh,
            contentColor = if (onImage) Color.White else scheme.onSurfaceVariant,
        ),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(if (onImage) 12.dp else 0.dp)
            .size(36.dp),
    ) {
        Icon(painterResource(R.drawable.cs_ic_close), contentDescription = label, modifier = Modifier.size(18.dp))
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun PromotionPreview() {
    MaterialTheme {
        DialogCard(Modifier.padding(20.dp), contentPadding = PaddingValues(0.dp)) {
            PromotionContent(
                card = PromoCard(
                    title = "Read every book free this week",
                    body = "Thousands of titles, no ads, offline reading.",
                    imageUrl = "https://example.com/cover.png",
                    ctaText = "Start reading",
                ),
                texts = PromotionTexts(),
                enabled = true,
                onClose = {},
                onOpen = {},
                onNotNow = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun PromotionNoImagePreview() {
    MaterialTheme {
        DialogCard(Modifier.padding(20.dp), contentPadding = PaddingValues(0.dp)) {
            PromotionContent(
                card = PromoCard(title = "Try the new reader", body = "Night mode and bigger fonts.", imageUrl = null, ctaText = null),
                texts = PromotionTexts(),
                enabled = true,
                onClose = {},
                onOpen = {},
                onNotNow = {},
            )
        }
    }
}
