package com.codesphere.sdk

import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.push.PushConfig
import okhttp3.OkHttpClient

public class CodesphereConfig(
    public val apiKey: String,
    public val baseUrl: String = DEFAULT_BASE_URL,
    public val httpClient: OkHttpClient? = null,
    public val retry: RetryPolicy = RetryPolicy.Interactive,
    public val logger: CodesphereLogger = CodesphereLogger.Silent,
    public val push: PushConfig = PushConfig(),
    public val debug: Boolean = false,
) {
    init {
        require(apiKey.isNotBlank()) { "Codesphere: apiKey is empty. Copy it from the console (Apps → your app)." }
    }

    public companion object {
        public const val DEFAULT_BASE_URL: String = "https://apps.codespherestudio.store/api/v1/"
    }
}
