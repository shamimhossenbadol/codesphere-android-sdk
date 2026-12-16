package com.codesphere.sdk.push

import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes

public class PushConfig private constructor(builder: Builder) {
    @DrawableRes
    public val smallIcon: Int = builder.smallIcon

    @ColorInt
    public val color: Int? = builder.color
    public val showInForeground: Boolean = builder.showInForeground

    public class Builder {
        @DrawableRes
        public var smallIcon: Int = 0

        @ColorInt
        public var color: Int? = null
        public var showInForeground: Boolean = true

        public fun build(): PushConfig = PushConfig(this)
    }
}

public fun PushConfig(configure: PushConfig.Builder.() -> Unit = {}): PushConfig = PushConfig.Builder().apply(configure).build()
