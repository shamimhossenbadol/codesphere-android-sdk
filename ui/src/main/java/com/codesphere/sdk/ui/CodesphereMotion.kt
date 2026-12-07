package com.codesphere.sdk.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * One motion language for every Codesphere surface: soft springs in, quick and quiet out.
 * Durations follow the system "animator duration scale", so "Remove animations" is respected.
 */
public object CodesphereMotion {
    /** Material 3 emphasized decelerate: content arriving. */
    public val EmphasizedDecelerate: CubicBezierEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Material 3 emphasized accelerate: content leaving. */
    public val EmphasizedAccelerate: CubicBezierEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** Surfaces settling in: a light overshoot, no wobble. */
    public fun <T> enterSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow + 80f)

    public fun <T> fadeIn(durationMillis: Int = 240): FiniteAnimationSpec<T> =
        tween(durationMillis, easing = EmphasizedDecelerate)

    public fun <T> exit(durationMillis: Int = 170): FiniteAnimationSpec<T> =
        tween(durationMillis, easing = EmphasizedAccelerate)

    /** Delay between items that arrive one after another. */
    public const val STAGGER_MILLIS: Int = 55
}
