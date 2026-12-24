package com.codesphere.sdk.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.seconds

private val PageTime = 8.seconds
private const val SLIDE_MILLIS = 700
private const val ROUNDS = 200
private val Peek = 30.dp
private val CardPadding = 22.dp

private class Quote(val source: String, val text: String)

@Composable
internal fun QuoteSlider(modifier: Modifier = Modifier) {
    val isBangla = isSdkBangla()
    val sources = stringArrayResource(if (isBangla) R.array.cs_donation_sources_bn else R.array.cs_donation_sources_en)
    val texts = stringArrayResource(if (isBangla) R.array.cs_donation_quotes_bn else R.array.cs_donation_quotes_en)
    val quotes = remember(isBangla) { sources.zip(texts, ::Quote) }
    val pager = rememberPagerState(quotes.size * ROUNDS / 2) { quotes.size * ROUNDS }
    AutoSlide(pager)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BoxWithConstraints {
            val quoteHeight = tallestQuote(quotes, maxWidth - (Peek + CardPadding) * 2)
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = Peek),
                pageSpacing = 10.dp,
                beyondViewportPageCount = 1
            ) { page ->
                QuoteCard(
                    quote = quotes[page % quotes.size],
                    quoteHeight = quoteHeight,
                    modifier = Modifier.graphicsLayer {
                        val focus = 1f - pager.getOffsetDistanceInPages(page).absoluteValue.coerceIn(0f, 1f)
                        alpha = lerp(0.5f, 1f, focus)
                        scaleY = lerp(0.88f, 1f, focus)
                    }
                )
            }
        }
        Dots(count = quotes.size, selected = pager.currentPage % quotes.size)
    }
}

@Composable
private fun AutoSlide(pager: PagerState) {
    val context = LocalContext.current
    val isDragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pager.settledPage, isDragged) {
        val isScreenReaderOn = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled
        if (isDragged || isScreenReaderOn == true) return@LaunchedEffect
        delay(PageTime)
        if (pager.canScrollForward) pager.animateScrollToPage(pager.settledPage + 1, animationSpec = tween(SLIDE_MILLIS))
    }
}

@Composable
private fun tallestQuote(quotes: List<Quote>, width: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge
    val density = LocalDensity.current
    return remember(quotes, width, style, density) {
        with(density) {
            val constraints = Constraints(maxWidth = width.roundToPx().coerceAtLeast(0))
            quotes.maxOf { measurer.measure(it.text, style, constraints = constraints).size.height }.toDp()
        }
    }
}

@Composable
private fun QuoteCard(quote: Quote, quoteHeight: Dp, modifier: Modifier = Modifier) = Surface(
    modifier = modifier.fillMaxWidth(),
    shape = DialogShape,
    color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
) {
    Box {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 58.dp, y = (-56).dp)
                .size(170.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.06f)),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(quote.source, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Box(Modifier.height(quoteHeight), contentAlignment = Alignment.Center) {
                Text(quote.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Dots(count: Int, selected: Int) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    repeat(count) { index ->
        val isSelected = index == selected
        val width by animateDpAsState(if (isSelected) 24.dp else 7.dp, tween(350), label = "dotWidth")
        val color by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.run { if (isSelected) primary else outline },
            animationSpec = tween(350),
            label = "dotColor"
        )
        Box(
            Modifier
                .width(width)
                .height(7.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}
