package com.codesphere.sdk.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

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
        contentPadding = PaddingValues(0.dp),
    ) {
        SoftUpdateContent(onUpdate = onUpdate, onLater = onLater, texts = texts)
    }
}

@Composable
private fun SoftUpdateContent(onUpdate: () -> Unit, onLater: () -> Unit, texts: UpdateTexts) {
    val scheme = MaterialTheme.colorScheme
    SoftUpdateHero()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 14.dp),
    ) {
        Staggered(1) { Pill(texts.badge ?: sdkText(R.array.cs_update_badge)) }
        Spacer(Modifier.height(12.dp))
        Staggered(2) {
            Text(
                text = texts.softTitle ?: sdkText(R.array.cs_update_soft_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Staggered(3) {
            Text(
                text = texts.softBody ?: sdkText(R.array.cs_update_soft_body),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(22.dp))
        Staggered(4) {
            PressButton(
                text = texts.update ?: sdkText(R.array.cs_update_now),
                onClick = onUpdate,
                height = 52.dp,
                icon = R.drawable.cs_ic_update,
            )
        }
        Spacer(Modifier.height(4.dp))
        Staggered(5) { QuietButton(texts.later ?: sdkText(R.array.cs_update_later), onClick = onLater) }
    }
}

@Composable
private fun SoftUpdateHero() {
    val scheme = MaterialTheme.colorScheme
    val shade = scheme.onPrimaryContainer.copy(alpha = 0.07f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .background(scheme.primaryContainer)
            .clipToBounds()
            .drawBehind {
                drawCircle(shade, radius = 92.dp.toPx())
                drawCircle(shade, radius = 60.dp.toPx())
            },
    ) {
        Staggered(0) {
            Box {
                AppMark(72.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(8.dp, 8.dp)
                        .size(30.dp)
                        .background(scheme.primaryContainer, CircleShape)
                        .padding(3.dp)
                        .background(scheme.primary, CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.cs_ic_update),
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppMark(size: Dp) {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val icon = remember(context, pixels) {
        runCatching {
            context.packageManager.getApplicationIcon(context.packageName).toBitmap(pixels, pixels).asImageBitmap()
        }.getOrNull()
    }
    if (icon == null) Gem(R.drawable.cs_ic_sparkle, size)
    else Image(icon, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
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
                        text = texts.forceTitle ?: sdkText(R.array.cs_update_force_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Staggered(2) {
                    Text(
                        text = texts.forceBody ?: sdkText(R.array.cs_update_force_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(32.dp))
                Staggered(3) {
                    PressButton(
                        text = texts.update ?: sdkText(R.array.cs_update_now),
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
            contentPadding = PaddingValues(0.dp),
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
