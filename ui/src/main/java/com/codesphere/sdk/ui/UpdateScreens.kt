package com.codesphere.sdk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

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
    CodesphereDialog(visible = visible, onDismissRequest = onLater, contentPadding = PaddingValues(0.dp)) {
        UpdateHero()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        ) {
            Staggered(0) { Pill(texts.badge ?: stringResource(R.string.cs_update_badge)) }
            Spacer(Modifier.height(14.dp))
            Staggered(1) {
                Text(
                    text = texts.softTitle ?: stringResource(R.string.cs_update_soft_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            Staggered(2) {
                Text(
                    text = texts.softBody ?: stringResource(R.string.cs_update_soft_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(24.dp))
            Staggered(3) {
                UpdateButton(text = texts.update ?: stringResource(R.string.cs_update_now), onClick = onUpdate, height = 54.dp)
            }
            Spacer(Modifier.height(4.dp))
            Staggered(4) {
                TextButton(
                    onClick = onLater,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(
                        texts.later ?: stringResource(R.string.cs_update_later),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
public fun ForceUpdateScreen(
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    texts: UpdateTexts = UpdateTexts(),
) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surface, modifier = modifier.fillMaxSize()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(scheme.primaryContainer.copy(alpha = 0.75f), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.3f),
                            radius = size.maxDimension * 0.55f,
                        ),
                    )
                }
                .safeDrawingPadding()
                .padding(28.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Staggered(0) { BreathingUpdateBadge(size = 96.dp) }
                Spacer(Modifier.height(32.dp))
                Staggered(1) {
                    Text(
                        text = texts.forceTitle ?: stringResource(R.string.cs_update_force_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Staggered(2) {
                    Text(
                        text = texts.forceBody ?: stringResource(R.string.cs_update_force_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(36.dp))
                Staggered(3) {
                    UpdateButton(text = texts.update ?: stringResource(R.string.cs_update_now), onClick = onUpdate, height = 56.dp)
                }
            }
        }
    }
}

@Composable
private fun UpdateHero() {
    val scheme = MaterialTheme.colorScheme
    val drift by rememberInfiniteTransition(label = "hero").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart),
        label = "drift",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surfaceContainerHigh)))
                val t = drift * 2f * PI.toFloat()
                val r = size.minDimension
                fun glow(color: Color, x: Float, y: Float, radius: Float) {
                    val center = Offset(size.width * x, size.height * y)
                    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
                }
                glow(scheme.primary.copy(alpha = 0.22f), 0.2f + 0.05f * cos(t), 0.25f + 0.08f * sin(t), r * 0.7f)
                glow(scheme.tertiary.copy(alpha = 0.2f), 0.82f - 0.05f * sin(t), 0.4f + 0.08f * cos(t), r * 0.6f)
            },
    ) { BreathingUpdateBadge(size = 72.dp) }
}

@Composable
private fun Pill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun UpdateButton(text: String, onClick: () -> Unit, height: Dp) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    Button(
        onClick = onClick,
        shape = CircleShape,
        interactionSource = interaction,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Icon(painterResource(R.drawable.cs_ic_update), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Staggered(index: Int, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((80L + index * CodesphereMotion.STAGGER_MILLIS.toLong()).milliseconds)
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
private fun BreathingUpdateBadge(size: Dp) {
    val infinite = rememberInfiniteTransition(label = "breathing")
    val halo by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "halo",
    )
    val breathe by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_600, easing = CodesphereMotion.EmphasizedDecelerate), RepeatMode.Reverse),
        label = "breathe",
    )
    val color = MaterialTheme.colorScheme.primary
    val floatPx = with(LocalDensity.current) { 3.dp.toPx() }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size * 1.42f)) {
        Box(
            Modifier
                .size(size)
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
            size = size,
            modifier = Modifier.graphicsLayer {
                val s = 1f + 0.04f * breathe
                scaleX = s
                scaleY = s
                translationY = -floatPx * breathe
            },
        )
    }
}

@Composable
private fun UpdateBadge(size: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
    ) {
        Icon(
            painter = painterResource(R.drawable.cs_ic_update),
            contentDescription = null,
            tint = scheme.onPrimary,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SoftUpdatePreview() {
    MaterialTheme { SoftUpdateDialog(visible = true, onUpdate = {}, onLater = {}) }
}

@Preview(showBackground = true)
@Composable
private fun ForceUpdatePreview() {
    MaterialTheme { ForceUpdateScreen(onUpdate = {}) }
}
