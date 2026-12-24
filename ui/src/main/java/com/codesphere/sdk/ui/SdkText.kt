package com.codesphere.sdk.ui

import androidx.annotation.ArrayRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringArrayResource

public val LocalCodesphereLanguage: ProvidableCompositionLocal<String> = staticCompositionLocalOf { "bangla" }

@Composable
internal fun isSdkBangla(): Boolean = isBangla(LocalCodesphereLanguage.current)

internal fun isBangla(language: String): Boolean =
    language.trim().lowercase() in setOf("bn", "ban", "bangla", "bengali", "বাংলা")

@Composable
internal fun sdkText(@ArrayRes id: Int, vararg args: Any): String {
    val texts = stringArrayResource(id)
    val text = if (isSdkBangla()) texts[1] else texts[0]
    return if (args.isEmpty()) text else text.format(*args)
}
