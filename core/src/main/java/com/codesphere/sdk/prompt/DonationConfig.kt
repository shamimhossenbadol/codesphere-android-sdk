package com.codesphere.sdk.prompt

public class DonationConfig private constructor(builder: Builder) {
    public val bkash: String? = builder.bkash?.trim()?.takeIf { it.isNotEmpty() }
    public val nagad: String? = builder.nagad?.trim()?.takeIf { it.isNotEmpty() }

    init {
        require(bkash != null || nagad != null) { "Codesphere: DonationConfig needs a bKash or a Nagad number." }
    }

    public class Builder {
        public var bkash: String? = null
        public var nagad: String? = null

        public fun build(): DonationConfig = DonationConfig(this)
    }
}

public fun DonationConfig(configure: DonationConfig.Builder.() -> Unit): DonationConfig =
    DonationConfig.Builder().apply(configure).build()
