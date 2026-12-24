package com.codesphere.sdk.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.codesphere.sdk.prompt.DonationConfig
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private val LogoPlate = Color(0xFFFFF6EC)

@Composable
internal fun DonationDialog(visible: Boolean, donation: DonationConfig, onClose: () -> Unit) {
    val instant = reducedMotion()
    val state = remember { MutableTransitionState(instant && visible) }
    state.targetState = visible
    if (!state.currentState && !state.targetState && state.isIdle) return

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = LocalView.current
        val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            window.setDimAmount(0f)
            window.setWindowAnimations(0)
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = isLight
                isAppearanceLightNavigationBars = isLight
            }
        }
        val transition = rememberTransition(state, label = "DonationDialog")
        val progress by transition.animateFloat(
            transitionSpec = {
                CodesphereMotion.soft(if (targetState) CodesphereMotion.SLOW_MILLIS else CodesphereMotion.BASE_MILLIS)
            },
            label = "page",
        ) { if (it) 1f else 0f }
        DonationPage(
            donation = donation,
            onClose = onClose,
            modifier = Modifier.graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * 48.dp.toPx()
            },
        )
    }
}

@Composable
private fun DonationPage(donation: DonationConfig, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(end = 8.dp, top = 4.dp),
            ) { Icon(painterResource(R.drawable.cs_ic_close), contentDescription = sdkText(R.array.cs_promo_close)) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 640.dp)
                    .padding(bottom = 24.dp),
            ) {
                Gem(R.drawable.cs_ic_donate, 68.dp)
                Spacer(Modifier.height(18.dp))
                Text(
                    text = sdkText(R.array.cs_donation_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = sdkText(R.array.cs_donation_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(20.dp))
                QuoteSlider()
                Payments(
                    donation = donation,
                    modifier = Modifier.padding(start = 20.dp, top = 24.dp, end = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun Payments(donation: DonationConfig, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = sdkText(R.array.cs_donation_copy_hint),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Column {
                donation.bkash?.let { PaymentRow(R.drawable.cs_bkash, sdkText(R.array.cs_donation_bkash), it) }
                if (donation.bkash != null && donation.nagad != null) HorizontalDivider(color = scheme.outlineVariant)
                donation.nagad?.let { PaymentRow(R.drawable.cs_nagad, sdkText(R.array.cs_donation_nagad), it) }
            }
        }
    }
}

@Composable
private fun PaymentRow(@DrawableRes logo: Int, name: String, number: String) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2.seconds)
            isCopied = false
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = sdkText(R.array.cs_donation_copy)) {
                context.copy(name, number)
                isCopied = true
            }
            .padding(16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp, 52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(LogoPlate),
        ) { Image(painterResource(logo), contentDescription = null, modifier = Modifier.size(52.dp, 36.dp)) }
        Column(Modifier.weight(1f)) {
            Text(number.inDigits(sdkText(R.array.cs_digits)), style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (isCopied) sdkText(R.array.cs_donation_copied) else name,
                style = MaterialTheme.typography.bodySmall,
                color = if (isCopied) scheme.primary else scheme.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(if (isCopied) R.drawable.cs_ic_check else R.drawable.cs_ic_copy),
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

internal fun String.inDigits(digits: String): String =
    map { if (it in '0'..'9') digits[it - '0'] else it }.joinToString("")

private fun Context.copy(label: String, text: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Preview(showBackground = true, widthDp = 380, heightDp = 820)
@Composable
private fun DonationPreview() {
    MaterialTheme {
        DonationPage(DonationConfig { bkash = "01700000000"; nagad = "01700000000" }, onClose = {})
    }
}
