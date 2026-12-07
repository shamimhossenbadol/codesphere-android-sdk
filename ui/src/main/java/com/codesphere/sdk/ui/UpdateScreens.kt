package com.codesphere.sdk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Texts of the update UI; `null` uses the built-in English / Bangla strings. */
public class UpdateTexts(
    public val softTitle: String? = null,
    public val softBody: String? = null,
    public val forceTitle: String? = null,
    public val forceBody: String? = null,
    public val update: String? = null,
    public val later: String? = null,
)

/** "A new version is ready" dialog with Update and Later. */
@Composable
public fun SoftUpdateDialog(
    visible: Boolean,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    texts: UpdateTexts = UpdateTexts(),
) {
    CodesphereDialog(visible = visible, onDismissRequest = onLater) {
        UpdateBadge(size = 56.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(18.dp))
        Text(
            text = texts.softTitle ?: stringResource(R.string.cs_update_soft_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = texts.softBody ?: stringResource(R.string.cs_update_soft_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onUpdate,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(texts.update ?: stringResource(R.string.cs_update_now), style = MaterialTheme.typography.labelLarge) }
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onLater,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(texts.later ?: stringResource(R.string.cs_update_later), style = MaterialTheme.typography.labelLarge) }
    }
}

/** Full-screen "Update required" with a softly breathing badge; items arrive one after another. */
@Composable
public fun ForceUpdateScreen(
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    texts: UpdateTexts = UpdateTexts(),
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Staggered(0) { BreathingUpdateBadge() }
                Spacer(Modifier.height(32.dp))
                Staggered(1) {
                    Text(
                        text = texts.forceTitle ?: stringResource(R.string.cs_update_force_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Staggered(2) {
                    Text(
                        text = texts.forceBody ?: stringResource(R.string.cs_update_force_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(36.dp))
                Staggered(3) {
                    Button(
                        onClick = onUpdate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text(texts.update ?: stringResource(R.string.cs_update_now), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

@Composable
private fun Staggered(index: Int, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(80L + index * CodesphereMotion.STAGGER_MILLIS.toLong())
        progress.animateTo(1f, CodesphereMotion.enterSpring())
    }
    val offsetPx = with(LocalDensity.current) { 18.dp.toPx() }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * offsetPx
        },
    ) { content() }
}

@Composable
private fun BreathingUpdateBadge() {
    val infinite = rememberInfiniteTransition(label = "breathing")
    val halo by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "halo",
    )
    val breathe by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1_200, easing = CodesphereMotion.EmphasizedDecelerate), RepeatMode.Reverse),
        label = "breathe",
    )
    val color = MaterialTheme.colorScheme.primary
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(136.dp)) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer {
                    val s = 1f + 0.42f * halo
                    scaleX = s
                    scaleY = s
                    alpha = 0.28f * (1f - halo)
                }
                .clip(CircleShape)
                .background(color),
        )
        UpdateBadge(
            size = 96.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            },
        )
    }
}

@Composable
private fun UpdateBadge(size: Dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
    ) {
        Icon(
            painter = painterResource(R.drawable.cs_ic_update),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForceUpdatePreview() {
    MaterialTheme { ForceUpdateScreen(onUpdate = {}) }
}
