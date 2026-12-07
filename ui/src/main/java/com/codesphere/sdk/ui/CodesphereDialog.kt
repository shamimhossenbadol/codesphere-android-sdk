package com.codesphere.sdk.ui

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * The base of every Codesphere dialog: a scrim that fades, a card that springs up from slightly
 * below and smaller, and a quick fade-out that runs to the end before the window closes.
 * Themed by your [MaterialTheme]; use it for your own dialogs too.
 *
 * @param visible drive it with state; the exit animation plays when this turns false.
 * @param onDismissRequest back press (if [dismissOnBack]) or a tap on the scrim (if [dismissOnScrimTap]).
 */
@Composable
public fun CodesphereDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissOnBack: Boolean = true,
    dismissOnScrimTap: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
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
        // We draw our own scrim and motion: switch off the window's dim and its stock animation.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }

        val transition = rememberTransition(state, label = "CodesphereDialog")
        val scrim by transition.animateFloat(
            transitionSpec = { if (targetState) CodesphereMotion.fadeIn(260) else CodesphereMotion.exit(200) },
            label = "scrim",
        ) { if (it) 1f else 0f }
        val alpha by transition.animateFloat(
            transitionSpec = { if (targetState) CodesphereMotion.fadeIn(200) else CodesphereMotion.exit(150) },
            label = "alpha",
        ) { if (it) 1f else 0f }
        val lift by transition.animateFloat(
            transitionSpec = { if (targetState) CodesphereMotion.enterSpring() else CodesphereMotion.exit(170) },
            label = "lift",
        ) { if (it) 1f else 0f }
        val offsetPx = with(LocalDensity.current) { 28.dp.toPx() }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f * scrim))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = dismissOnScrimTap && visible,
                        onClick = onDismissRequest,
                    ),
            )
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
                shadowElevation = 18.dp,
                modifier = modifier
                    .safeDrawingPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        val scale = 0.9f + 0.1f * lift
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - lift) * offsetPx
                    }
                    .semantics { dialog() },
            ) {
                Column(Modifier.padding(24.dp), content = content)
            }
        }
    }
}
