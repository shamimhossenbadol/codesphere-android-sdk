package com.codesphere.sdk.ui

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

internal val DialogShape = RoundedCornerShape(24.dp)

@Composable
public fun CodesphereDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissOnBack: Boolean = true,
    dismissOnScrimTap: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val instant = reducedMotion()
    val state = remember { MutableTransitionState(instant && visible) }
    state.targetState = visible
    if (!state.currentState && !state.targetState && state.isIdle) return

    Dialog(
        onDismissRequest = { if (dismissOnBack) onDismissRequest() },
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBack,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }

        val transition = rememberTransition(state, label = "CodesphereDialog")
        val scrim by transition.animateFloat(
            transitionSpec = {
                if (targetState) CodesphereMotion.soft(CodesphereMotion.BASE_MILLIS) else CodesphereMotion.soft(CodesphereMotion.FAST_MILLIS + 40)
            },
            label = "scrim",
        ) { if (it) 1f else 0f }
        val card by transition.animateFloat(
            transitionSpec = {
                if (targetState) CodesphereMotion.soft(CodesphereMotion.BASE_MILLIS + 40) else CodesphereMotion.soft(CodesphereMotion.FAST_MILLIS)
            },
            label = "card",
        ) { if (it) 1f else 0f }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrim }
                    .background(Color.Black.copy(alpha = 0.44f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = dismissOnScrimTap && visible,
                        onClick = onDismissRequest,
                    ),
            )
            DialogCard(
                contentPadding = contentPadding,
                content = content,
                modifier = modifier
                    .safeDrawingPadding()
                    .imePadding()
                    .padding(20.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = card
                        val scale = 0.97f + 0.03f * card
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

@Composable
internal fun DialogCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = DialogShape,
        color = scheme.surface,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = modifier
            .shadow(
                elevation = 16.dp,
                shape = DialogShape,
                ambientColor = scheme.primary.copy(alpha = 0.5f),
                spotColor = scheme.primary.copy(alpha = 0.5f),
            )
            .semantics { dialog() },
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun DialogCardPreview() {
    MaterialTheme {
        DialogCard(Modifier.padding(20.dp)) {
            Gem(R.drawable.cs_ic_bell, 52.dp)
            Text("Dialog title", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        }
    }
}
