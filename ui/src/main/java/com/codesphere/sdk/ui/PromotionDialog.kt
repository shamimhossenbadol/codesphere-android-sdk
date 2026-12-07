package com.codesphere.sdk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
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
    val visible = current?.id == promotion.id

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(promotion.id, visible) { if (visible) Codesphere.promotions.markShown(promotion) }

    CodesphereDialog(
        visible = visible,
        onDismissRequest = { Codesphere.promotions.close(promotion) },
        contentPadding = PaddingValues(0.dp),
    ) {
        val imageUrl = promotion.imageUrl?.takeIf { it.isNotBlank() }
        Box(Modifier.fillMaxWidth()) {
            if (imageUrl != null) PromoImage(imageUrl, promotion.id) else PromoGlow()
            CloseButton(
                onOverImage = imageUrl != null,
                label = texts.close ?: stringResource(R.string.cs_promo_close),
                enabled = visible,
                onClick = { Codesphere.promotions.close(promotion) },
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        ) {
            Staggered(0) { Pill(texts.badge ?: stringResource(R.string.cs_promo_badge)) }
            Spacer(Modifier.height(14.dp))
            Staggered(1) {
                Text(
                    text = promotion.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            promotion.body?.takeIf { it.isNotBlank() }?.let { body ->
                Spacer(Modifier.height(8.dp))
                Staggered(2) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Staggered(3) {
                PressButton(
                    text = promotion.ctaText?.takeIf { it.isNotBlank() } ?: texts.open ?: stringResource(R.string.cs_promo_open),
                    onClick = { scope.launch { Codesphere.promotions.open(context, promotion) } },
                    height = 54.dp,
                    enabled = visible,
                )
            }
            Spacer(Modifier.height(4.dp))
            Staggered(4) {
                TextButton(
                    onClick = { Codesphere.promotions.dismiss(promotion) },
                    enabled = visible,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(
                        texts.notNow ?: stringResource(R.string.cs_promo_not_now),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The image edge to edge, settling from a slight zoom, fading into the card at the bottom. */
@Composable
private fun PromoImage(url: String, id: Long) {
    val zoom = remember(id) { Animatable(1.08f) }
    LaunchedEffect(id) { zoom.animateTo(1f, tween(1_400, easing = CodesphereMotion.EmphasizedDecelerate)) }
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clipToBounds()) {
        RemoteImage(
            url = url,
            size = 440.dp,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.value
                scaleY = zoom.value
            },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, surface))),
        )
    }
    Spacer(Modifier.height(4.dp))
}

/** No image: a soft colour band so the card still opens with something to look at. */
@Composable
private fun PromoGlow() {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surfaceContainerHigh)))
                val r = size.width * 0.5f
                val center = Offset(size.width * 0.22f, 0f)
                drawCircle(Brush.radialGradient(listOf(scheme.tertiary.copy(alpha = 0.22f), Color.Transparent), center, r), r, center)
            },
    )
}

@Composable
private fun BoxScope.CloseButton(onOverImage: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (onOverImage) Color.Black.copy(alpha = 0.36f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            contentColor = if (onOverImage) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(36.dp),
    ) {
        Icon(painterResource(R.drawable.cs_ic_close), contentDescription = label, modifier = Modifier.size(18.dp))
    }
}
