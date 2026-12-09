package com.codesphere.sdk.push

import android.app.Activity
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes

public class PushConfig(
    public val enabled: Boolean = true,
    @param:DrawableRes public val smallIcon: Int = 0,
    @param:ColorInt public val color: Int? = null,
    public val showInForeground: Boolean = true,
    public val onOpen: ((activity: Activity, link: String) -> Boolean)? = null,
)
