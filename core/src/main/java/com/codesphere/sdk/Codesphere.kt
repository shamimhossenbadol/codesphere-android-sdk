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
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.DeviceInfo
import com.codesphere.sdk.internal.EventFactory
import com.codesphere.sdk.internal.LaunchQueue
import com.codesphere.sdk.internal.SessionTracker
import com.codesphere.sdk.internal.KeystoreCipher
import com.codesphere.sdk.internal.TokenStore
import com.codesphere.sdk.auth.CodesphereAuth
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
import kotlinx.coroutines.launch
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

    /** Accounts: sign-up, login, profile, passwords, sign-out, account deletion. */
    public val auth: CodesphereAuth get() = require().auth

    /** This install's id (`X-Install-Id`). */
    public val installId: String get() = require().device.installId

    /** Calls `/bootstrap` now, e.g. after sign-in or on pull-to-refresh. */
    public fun refresh() {
        require().launch.refresh()
    }

    /**
     * Records a custom event; it is queued on disk and sent with the next launch call.
     *
     * - [name]: snake_case, a–z first, up to 60 characters (`book_open`);
     * - [props]: up to 20 snake_case keys; values are strings (≤ 200 chars), numbers, booleans or enums
     *   (sent as their lowercase name); `null` values are left out; ≤ 2000 characters as JSON.
     *
     * Returns false (and logs why) when the event breaks a rule or analytics is off. Safe on any thread.
     */
    @JvmStatic
    @JvmOverloads
    public fun track(name: String, props: Map<String, Any?> = emptyMap()): Boolean = require().track(name, props)

    /**
     * Analytics on or off for this install (default on), saved on the phone. Turning it off drops the
     * queued events and stops recording events and sessions; launch calls still happen.
     */
    public var analyticsEnabled: Boolean
        get() = require().analyticsEnabled
        set(value) {
            require().analyticsEnabled = value
        }

    private fun require(): Instance = instance
        ?: error("Codesphere is not initialized. Call Codesphere.init(context, config) in Application.onCreate().")

    private class Instance(context: Context, private val config: CodesphereConfig) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Lifecycle work runs here, one step at a time and in order, off the main thread. */
        private val serial = Dispatchers.IO.limitedParallelism(1)
        private val files = SdkFiles(context)
        private val prefs = FileKeyValueStore(files.file("state.properties"))
        val device = DeviceInfo(context, prefs)

        private val tokens = TokenStore(prefs, KeystoreCipher(), config.logger)

        private val clock = ServerClock()

        val queue: AnalyticsQueue by lazy {
            AnalyticsQueue(FilePayloadStore(files.file("queue.json")), scope, clock::now, config.logger)
        }

        private val sessions: SessionTracker by lazy {
            SessionTracker(prefs, queue, scope, clock::now, isEnabled = { analyticsEnabled })
        }

        var analyticsEnabled: Boolean
            get() = prefs.getString(KEY_ANALYTICS_OFF) == null
            set(value) {
                if (value == analyticsEnabled) return
                prefs.putString(KEY_ANALYTICS_OFF, if (value) null else "1")
                if (!value) scope.launch(serial) { queue.clear(); queue.flush() }
            }

        fun track(name: String, props: Map<String, Any?>): Boolean {
            if (!analyticsEnabled) return false
            return when (val result = EventFactory.create(name, props, clock.now())) {
                is EventFactory.Result.Ok -> {
                    queue.addEvent(result.event)
                    true
                }
                is EventFactory.Result.Invalid -> {
                    config.logger.log(CodesphereLogger.Level.WARN, "track ignored: ${result.reason}", null)
                    false
                }
            }
        }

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
            token = { tokens.current() },
            clock = clock,
            logger = config.logger,
            isArchived = { launch.archived() },
            onArchived = { launch.markArchived() },
            onAuthRequired = { tokens.set(null) },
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
            onSessionInvalid = { tokens.set(null) },
            queue = object : LaunchQueue {
                // Analytics off: send nothing; the queue was cleared when it was turned off.
                override fun prepare() = if (analyticsEnabled) queue.prepare() else JsonObject(emptyMap())
                override fun delivered() = queue.delivered()
                override fun tooLarge() = queue.tooLarge()
            },
        )

        val auth: CodesphereAuth by lazy { CodesphereAuth(engine, tokens, launch, device::launchBody, scope) }

        fun start() {
            launch.start()
            // Load the queue and report a session the last process left open, before the first launch.
            scope.launch(serial) {
                tokens.ensureLoaded() // Keystore work off the main thread, before the first call
                sessions.recover()
            }
            val observer = object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    // Session first, so a session that just ended rides on this launch call.
                    scope.launch(serial) {
                        sessions.onForeground()
                        launch.onForeground()
                    }
                }

                override fun onStop(owner: LifecycleOwner) {
                    scope.launch(serial) {
                        sessions.onBackground()
                        queue.flush()
                        launch.onBackground()
                    }
                }
            }
            val register = { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
            if (Looper.myLooper() == Looper.getMainLooper()) register() else Handler(Looper.getMainLooper()).post { register() }
        }

        private companion object {
            const val KEY_ANALYTICS_OFF = "analytics_off"
        }

        private fun normalize(url: String) = url.trim().let { if (it.endsWith("/")) it else "$it/" }.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Codesphere: baseUrl is not a valid URL: $url")
    }
}
