package com.codesphere.sdk.ui

import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.prompt.Prompt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@Composable
internal fun Prompts(enabled: Boolean) {
    val prompts = Codesphere.prompts
    val current by prompts.current.collectAsStateWithLifecycle()
    val donation by prompts.donation.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    var isAppDrawn by remember { mutableStateOf(false) }
    LaunchedEffect(view) {
        view.awaitDraw()
        isAppDrawn = true
    }
    val shown = current.takeIf { enabled && isAppDrawn }

    ReviewDialog(
        visible = shown == Prompt.REVIEW,
        onReview = { prompts.openReview(context) },
        onLater = prompts::close,
    )
    donation?.let { DonationDialog(visible = shown == Prompt.DONATION, donation = it, onClose = prompts::close) }
}

private suspend fun View.awaitDraw() = suspendCancellableCoroutine { continuation ->
    val listener = object : ViewTreeObserver.OnDrawListener {
        private var isDrawn = false

        override fun onDraw() {
            if (isDrawn) return
            isDrawn = true
            post {
                viewTreeObserver.removeOnDrawListener(this)
                if (continuation.isActive) continuation.resume(Unit)
            }
        }
    }
    viewTreeObserver.addOnDrawListener(listener)
    continuation.invokeOnCancellation { post { viewTreeObserver.removeOnDrawListener(listener) } }
    invalidate()
}

@Composable
private fun ReviewDialog(visible: Boolean, onReview: () -> Unit, onLater: () -> Unit) {
    CodesphereDialog(
        visible = visible,
        onDismissRequest = onLater,
        contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 16.dp),
    ) { ReviewContent(enabled = visible, onReview = onReview, onLater = onLater) }
}

@Composable
private fun ReviewContent(enabled: Boolean, onReview: () -> Unit, onLater: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Staggered(0) { Gem(R.drawable.cs_ic_star, 52.dp) }
    Spacer(Modifier.height(18.dp))
    Staggered(1) {
        Text(
            text = sdkText(R.array.cs_review_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Spacer(Modifier.height(6.dp))
    Staggered(2) {
        Text(
            text = sdkText(R.array.cs_review_body),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Spacer(Modifier.height(24.dp))
    Staggered(3) { PressButton(sdkText(R.array.cs_review_write), onClick = onReview, height = 48.dp, enabled = enabled) }
    Spacer(Modifier.height(4.dp))
    Staggered(4) { QuietButton(sdkText(R.array.cs_promo_not_now), onClick = onLater, enabled = enabled) }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun ReviewPreview() {
    MaterialTheme {
        DialogCard(Modifier.padding(20.dp)) { ReviewContent(enabled = true, onReview = {}, onLater = {}) }
    }
}
