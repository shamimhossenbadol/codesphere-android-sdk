package com.codesphere.sdk

import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.push.PushConfig
import okhttp3.OkHttpClient

/**
 * Settings for [Codesphere.init].
 *
 * @param apiKey the app's key from the console (Apps → your app). Keep it in `BuildConfig`, not in code.
 * @param baseUrl the console's API root; change it only for a local or staging console.
 * @param httpClient optional base client (your interceptors, certificate pinning); the SDK derives its own from it.
 * @param retry retries for [Codesphere.api] calls; the launch call always retries until it succeeds.
 * @param logger where the SDK logs; [CodesphereLogger.Silent] by default.
 * @param push push notification settings ([PushConfig]).
 * @param debug logs every request and answer to Logcat (tag `Codesphere`) with secrets masked, plus the
 *   SDK's own steps. Pass `BuildConfig.DEBUG`: bodies hold personal data such as emails and profiles.
 *   With [logger] left at Silent, debug logs to Logcat; a custom [logger] receives the lines instead.
 */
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
