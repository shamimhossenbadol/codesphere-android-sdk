package com.codesphere.sdk

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.codesphere.sdk.api.CodesphereApi
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.DeviceInfo
import com.codesphere.sdk.internal.FileKeyValueStore
import com.codesphere.sdk.internal.FilePayloadStore
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.SdkFiles
import com.codesphere.sdk.internal.ServerClock
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The Codesphere SDK. Call [init] once in `Application.onCreate`; everything else is automatic.
 *
 * ```kotlin
 * class App : Application() {
 *     override fun onCreate() {
 *         super.onCreate()
 *         Codesphere.init(this, CodesphereConfig(apiKey = BuildConfig.CODESPHERE_KEY))
 *     }
 * }
 * ```
 */
public object Codesphere {
    /** Version of this SDK, also sent as `X-Sdk-Version`. */
    public const val VERSION: String = BuildConfig.SDK_VERSION

    @Volatile
    private var instance: Instance? = null

    public val isInitialized: Boolean get() = instance != null

    /**
     * Starts the SDK: loads the cached launch payload and calls `/bootstrap` when the app comes to the
     * foreground (not when a background service wakes the process, so opens are counted honestly).
     * Safe to call more than once; later calls are ignored.
     */
    @JvmStatic
    public fun init(context: Context, config: CodesphereConfig) {
        if (instance != null) return
        synchronized(this) {
            if (instance != null) return
            instance = Instance(context.applicationContext, config).also { it.start() }
        }
    }

    /** Launch state: cached payload at once, then the fresh one. */
    public val launch: StateFlow<LaunchState> get() = require().launch.state

    /** Update policy for this build, from the launch payload. */
    public val update: StateFlow<UpdatePolicy> get() = require().launch.update

    /** Authenticated client for any endpoint, module APIs included. */
    public val api: CodesphereApi get() = require().api

    /** This install's id (`X-Install-Id`). */
    public val installId: String get() = require().device.installId

    /** Calls `/bootstrap` now, e.g. after sign-in or on pull-to-refresh. */
    public fun refresh() {
        require().launch.refresh()
    }

    private fun require(): Instance = instance
        ?: error("Codesphere is not initialized. Call Codesphere.init(context, config) in Application.onCreate().")

    private class Instance(context: Context, config: CodesphereConfig) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val files = SdkFiles(context)
        private val prefs = FileKeyValueStore(files.file("state.properties"))
        val device = DeviceInfo(context, prefs)

        @Volatile
        private var token: String? = null

        private val engine = HttpEngine(
            client = (config.httpClient?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(40, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", device.userAgent).build())
                }
                .build(),
            baseUrl = normalize(config.baseUrl),
            headers = { device.headers() + ("X-App-Key" to config.apiKey) },
            token = { token },
            clock = ServerClock(),
            logger = config.logger,
            isArchived = { launch.archived() },
            onArchived = { launch.markArchived() },
            onAuthRequired = { token = null },
        )

        val api = CodesphereApi(engine, config.retry)

        val launch: LaunchController = LaunchController(
            scope = scope,
            call = { body ->
                engine.execute(
                    HttpMethod.POST, "bootstrap", JsonObject.serializer(),
                    body = body, retry = RetryPolicy.None, idempotent = true,
                )
            },
            requestBody = device::launchBody,
            payloadStore = FilePayloadStore(files.file("launch.json")),
            prefs = prefs,
            currentVersion = device.versionCode,
            logger = config.logger,
            onSessionInvalid = { token = null },
        )

        fun start() {
            launch.start()
            val observer = object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = launch.onForeground()
                override fun onStop(owner: LifecycleOwner) = launch.onBackground()
            }
            val register = { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
            if (Looper.myLooper() == Looper.getMainLooper()) register() else Handler(Looper.getMainLooper()).post { register() }
        }

        private fun normalize(url: String) = url.trim().let { if (it.endsWith("/")) it else "$it/" }.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Codesphere: baseUrl is not a valid URL: $url")
    }
}
