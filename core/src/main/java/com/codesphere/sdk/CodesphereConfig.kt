package com.codesphere.sdk

import android.app.Activity
import com.codesphere.sdk.api.RetryPolicy
import okhttp3.OkHttpClient

public class CodesphereConfig private constructor(builder: Builder) {
    public val apiKey: String = builder.apiKey
    public val baseUrl: String = builder.baseUrl
    public val httpClient: OkHttpClient? = builder.httpClient
    public val retry: RetryPolicy = builder.retry
    public val logger: CodesphereLogger = builder.logger
    public val debug: Boolean = builder.debug
    public val collectDeviceId: Boolean = builder.collectDeviceId
    public val analyticsEnabledByDefault: Boolean = builder.analyticsEnabledByDefault
    public val linkSchemes: Set<String> = builder.linkSchemes.toSet()
    public val openWebLinksInBrowser: Boolean = builder.openWebLinksInBrowser
    public val onOpenLink: ((activity: Activity, link: String) -> Boolean)? = builder.onOpenLink

    init {
        require(apiKey.isNotBlank()) { "Codesphere: apiKey is empty. Copy it from the console (Apps → your app)." }
    }

    public class Builder(public val apiKey: String) {
        public var baseUrl: String = DEFAULT_BASE_URL
        public var httpClient: OkHttpClient? = null
        public var retry: RetryPolicy = RetryPolicy.Interactive
        public var logger: CodesphereLogger = CodesphereLogger.Silent
        public var debug: Boolean = false
        public var collectDeviceId: Boolean = true
        public var analyticsEnabledByDefault: Boolean = true
        public var linkSchemes: Set<String> = emptySet()
        public var openWebLinksInBrowser: Boolean = false
        public var onOpenLink: ((activity: Activity, link: String) -> Boolean)? = null

        public fun build(): CodesphereConfig = CodesphereConfig(this)
    }

    public companion object {
        public const val DEFAULT_BASE_URL: String = "https://apps.codespherestudio.store/api/v1/"
    }
}

public fun CodesphereConfig(apiKey: String, configure: CodesphereConfig.Builder.() -> Unit = {}): CodesphereConfig =
    CodesphereConfig.Builder(apiKey).apply(configure).build()
