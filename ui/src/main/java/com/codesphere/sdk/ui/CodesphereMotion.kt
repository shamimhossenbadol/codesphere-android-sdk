package com.codesphere.sdk.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

public object CodesphereMotion {
    public const val FAST_MILLIS: Int = 140
    public const val BASE_MILLIS: Int = 240
    public const val SLOW_MILLIS: Int = 420
    public const val STAGGER_MILLIS: Int = 50

    public val EaseSoft: CubicBezierEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    public val EmphasizedDecelerate: CubicBezierEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    public val EmphasizedAccelerate: CubicBezierEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    public fun <T> soft(durationMillis: Int = BASE_MILLIS, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, EaseSoft)

    public fun <T> enterSpring(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
    public fun <T> fadeIn(durationMillis: Int = BASE_MILLIS): FiniteAnimationSpec<T> = tween(durationMillis, easing = EaseSoft)
    public fun <T> exit(durationMillis: Int = FAST_MILLIS): FiniteAnimationSpec<T> = tween(durationMillis, easing = EaseSoft)
}
