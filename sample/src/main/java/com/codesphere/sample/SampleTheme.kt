package com.codesphere.sample

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.codesphere.sdk.ui.LocalCodesphereLanguage

internal val BrandColor = Color(0xFF5650E0)

private val LightColors = lightColorScheme(
    primary = BrandColor,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E6FF),
    onPrimaryContainer = Color(0xFF3730A3),
    secondaryContainer = Color(0xFFE6E6FF),
    onSecondaryContainer = Color(0xFF3730A3),
    background = Color(0xFFF8F8FC),
    onBackground = Color(0xFF1B1B2B),
    surface = Color.White,
    onSurface = Color(0xFF1B1B2B),
    onSurfaceVariant = Color(0xFF5C5C72),
    surfaceContainerLow = Color(0xFFF6F6FB),
    surfaceContainer = Color(0xFFF1F1F8),
    surfaceContainerHigh = Color(0xFFECECF5),
    outline = Color(0xFF9A9AB0),
    outlineVariant = Color(0xFFE4E4EE),
    error = Color(0xFFD03A4B),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9A6FF),
    onPrimary = Color(0xFF1C1770),
    primaryContainer = Color(0xFF2E2A6B),
    onPrimaryContainer = Color(0xFFE3E2FF),
    secondaryContainer = Color(0xFF2E2A6B),
    onSecondaryContainer = Color(0xFFE3E2FF),
    background = Color(0xFF0E0E16),
    onBackground = Color(0xFFECECF6),
    surface = Color(0xFF171722),
    onSurface = Color(0xFFECECF6),
    onSurfaceVariant = Color(0xFFA8A8BE),
    surfaceContainerLow = Color(0xFF1D1D2A),
    surfaceContainer = Color(0xFF212130),
    surfaceContainerHigh = Color(0xFF29293A),
    outline = Color(0xFF6B6B82),
    outlineVariant = Color(0xFF2C2C3D),
    error = Color(0xFFFF9AA5),
)

@Composable
internal fun SampleTheme(language: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCodesphereLanguage provides language) {
        MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
    }
}
