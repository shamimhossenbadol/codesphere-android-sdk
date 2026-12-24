@file:OptIn(InternalCodesphereApi::class)

package com.codesphere.sdk

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.CodesphereApi
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.auth.CodesphereAuth
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.DeepLinks
import com.codesphere.sdk.internal.DeviceInfo
import com.codesphere.sdk.internal.EventFactory
import com.codesphere.sdk.internal.Features
import com.codesphere.sdk.internal.FileKeyValueStore
import com.codesphere.sdk.internal.FilePayloadStore
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.HttpLog
import com.codesphere.sdk.internal.KeystoreCipher
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.LaunchQueue
import com.codesphere.sdk.internal.MemoryKeyValueStore
import com.codesphere.sdk.internal.MemoryPayloadStore
import com.codesphere.sdk.internal.SdkFiles
import com.codesphere.sdk.internal.SdkFlags
import com.codesphere.sdk.internal.ServerClock
import com.codesphere.sdk.internal.SessionTracker
import com.codesphere.sdk.internal.StoreLinks
import com.codesphere.sdk.internal.TokenStore
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import com.codesphere.sdk.launch.payloadOrNull
import com.codesphere.sdk.notifications.CodesphereNotifications
import com.codesphere.sdk.promo.CodesphereMoreApps
import com.codesphere.sdk.promo.CodespherePromotions
import com.codesphere.sdk.prompt.CodespherePrompts
import com.codesphere.sdk.prompt.DonationConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

public object Codesphere {
    public const val VERSION: String = BuildConfig.SDK_VERSION

    @SuppressLint("StaticFieldLeak")
    @Volatile
    private var instance: Instance? = null

    private val warned = ConcurrentHashMap.newKeySet<String>()

    private val dormant: Dormant by lazy { Dormant() }

    private val donation = MutableStateFlow<DonationConfig?>(null)

    public val isInitialized: Boolean get() = instance != null

    @JvmStatic
    public fun init(context: Context, config: CodesphereConfig) {
        if (instance != null) return
        synchronized(this) {
            if (instance != null) return
            val app = context.applicationContext ?: context
            val logger = config.logger.takeUnless { config.debug && it === CodesphereLogger.Silent } ?: CodesphereLogger.Logcat
            if (!isMainProcess(app)) {
                logger.log(CodesphereLogger.Level.INFO, "Codesphere.init skipped: not the app's main process", null)
                return
            }
            instance = try {
                Instance(app, config, logger).also { it.start() }
            } catch (e: RuntimeException) {
                logger.log(CodesphereLogger.Level.ERROR, "Codesphere.init failed; the SDK stays off", e)
                null
            }
        }
    }

    public val launch: StateFlow<LaunchState> get() = instance?.launch?.state ?: dormant("launch").launchState

    public val update: StateFlow<UpdatePolicy> get() = instance?.launch?.update ?: dormant("update").update

    public val api: CodesphereApi get() = instance?.api ?: dormant("api").api

    public val auth: CodesphereAuth get() = instance?.auth ?: dormant("auth").auth

    public val notifications: CodesphereNotifications get() = instance?.notifications ?: dormant("notifications").notifications

    public val promotions: CodespherePromotions get() = instance?.promotions ?: dormant("promotions").promotions

    public val moreApps: CodesphereMoreApps get() = instance?.moreApps ?: dormant("moreApps").moreApps

    public val prompts: CodespherePrompts get() = instance?.prompts ?: dormant.prompts

    @JvmStatic
    public fun enableDonation(config: DonationConfig) {
        donation.value = config
    }

    public suspend fun installId(): String = instance?.installId() ?: run {
        warn("installId")
        ""
    }

    public fun refresh() {
        instance?.launch?.refresh() ?: warn("refresh")
    }

    @JvmStatic
    @JvmOverloads
    public fun track(name: String, props: Map<String, Any?> = emptyMap()): Boolean {
        val current = instance ?: return false.also { warn("track") }
        return current.guard("track", false) { current.track(name, props) }
    }

    public var analyticsEnabled: Boolean
        get() = instance?.analyticsEnabled ?: false
        set(value) {
            val current = instance ?: return warn("analyticsEnabled")
            current.guard("analyticsEnabled", Unit) { current.analyticsEnabled = value }
        }

    @InternalCodesphereApi
    public val host: CodesphereHost? get() = instance

    private fun dormant(what: String): Dormant {
        warn(what)
        return dormant
    }

    private fun warn(what: String) {
        if (warned.add(what)) {
            CodesphereLogger.Logcat.log(
                CodesphereLogger.Level.WARN,
                "Codesphere.$what used before Codesphere.init(context, config): ignored. Call init in Application.onCreate().",
                null,
            )
        }
    }

    private fun isMainProcess(context: Context): Boolean = try {
        val main = context.applicationInfo?.processName ?: context.packageName
        val current = if (Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName()
        } else {
            val pid = Process.myPid()
            context.getSystemService(ActivityManager::class.java)?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
        }
        current == null || current == main
    } catch (_: RuntimeException) {
        true
    }

    private class Dormant {
        val logger: CodesphereLogger = CodesphereLogger.Logcat
        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
                logger.log(CodesphereLogger.Level.ERROR, "Codesphere: background task failed", e)
            },
        )
        val launchState: StateFlow<LaunchState> = MutableStateFlow(LaunchState.Failed(ApiError.notInitialized)).asStateFlow()
        val update: StateFlow<UpdatePolicy> = MutableStateFlow<UpdatePolicy>(UpdatePolicy.None).asStateFlow()
        private val client = OkHttpClient()
        private val engine = HttpEngine(
            client = client,
            baseUrl = "https://localhost/".toHttpUrl(),
            headers = { emptyMap() },
            token = { null },
            clock = ServerClock(),
            logger = logger,
            refuse = { ApiError.notInitialized },
        )
        private val queue = AnalyticsQueue(MemoryPayloadStore(), scope, System::currentTimeMillis, logger)
        private val links = DeepLinks(emptySet(), false, null, logger)
        private val storeLinks = StoreLinks(client, logger, links)
        private val controller = LaunchController(
            scope = scope,
            call = { ApiResult.Err(ApiError.notInitialized) },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryPayloadStore(),
            currentVersion = { 0 },
            logger = logger,
        )
        val api = CodesphereApi(engine, RetryPolicy.None)
        val auth = CodesphereAuth(engine, TokenStore(MemoryKeyValueStore(), null, logger), controller, { JsonObject(emptyMap()) }, scope)
        val notifications = CodesphereNotifications(engine, queue, launchState, RetryPolicy.None, links, scope)
        val promotions = CodespherePromotions(queue, MemoryKeyValueStore(), storeLinks, launchState, scope, VERSION)
        val moreApps = CodesphereMoreApps(storeLinks, launchState, scope)
        val prompts = CodespherePrompts(MemoryKeyValueStore(), storeLinks, donation) { _, _ -> }
    }

    private class Instance(
        override val context: Context,
        private val config: CodesphereConfig,
        override val logger: CodesphereLogger,
    ) : CodesphereHost {
        override val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
                logger.log(CodesphereLogger.Level.ERROR, "Codesphere: background task failed", e)
            },
        )
        override val serial: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
        private val disk = Dispatchers.IO.limitedParallelism(1)
        private val files = SdkFiles(context)
        private val prefs = FileKeyValueStore(files.file("state.properties"), logger) { task -> scope.launch(disk) { task.run() } }
        private val device = DeviceInfo(context, prefs, config.collectDeviceId)
        private val tokens = TokenStore(prefs, KeystoreCipher(), logger)
        private val clock = ServerClock()
        private val queue = AnalyticsQueue(FilePayloadStore(files.file("queue.json")), scope, clock::now, logger)
        private val extensions = CopyOnWriteArrayList<CodesphereExtension>()

        @Volatile
        private var analyticsOff: Boolean? = null

        private val sessions = SessionTracker(prefs, queue, scope, clock::now, isEnabled = { analyticsEnabled && features.analytics })

        private val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        override val httpClient: OkHttpClient = (config.httpClient?.newBuilder() ?: OkHttpClient.Builder())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", device.userAgent).build())
            }
            .build()

        private val engine = HttpEngine(
            client = httpClient,
            baseUrl = normalize(config.baseUrl),
            headers = { device.headers() + ("X-App-Key" to config.apiKey) },
            token = { tokens.currentLoaded() },
            clock = clock,
            logger = logger,
            refuse = { launch.archivedError() },
            onArchived = { launch.markArchived() },
            onAuthRequired = { tokens.set(null) },
            log = HttpLog(logger, enabled = config.debug, bodies = config.debug && debuggable),
        )

        private val launchQueue = object : LaunchQueue {
            @Volatile
            private var attached = false

            override fun prepare(): JsonObject {
                val now = features
                attached = !now.outdated
                if (!attached) return JsonObject(emptyMap())
                if (!now.analytics || !analyticsEnabled) queue.clearAnalytics()
                return queue.prepare()
            }

            override fun delivered() {
                if (attached) queue.delivered()
            }

            override fun tooLarge(): Boolean = attached && queue.tooLarge()
        }

        val launch: LaunchController = LaunchController(
            scope = scope,
            call = { body ->
                engine.execute(
                    HttpMethod.POST, "bootstrap", JsonObject.serializer(),
                    body = body, retry = RetryPolicy.None, idempotent = true,
                )
            },
            requestBody = ::deviceBody,
            payloadStore = FilePayloadStore(files.file("launch.json")),
            currentVersion = { device.versionCode },
            logger = logger,
            onSessionInvalid = { tokens.update(null) },
            queue = launchQueue,
        )

        private val features: Features
            get() = (launch.state.value.payloadOrNull?.sdk ?: SdkFlags.Default).features(VERSION)

        override val pushAllowed: Boolean get() = features.push

        override val deviceKnown: Boolean get() = launch.state.value.payloadOrNull?.device != null

        val api = CodesphereApi(engine, config.retry)

        val auth = CodesphereAuth(engine, tokens, launch, ::deviceBody, scope)

        private val links = DeepLinks(config.linkSchemes, config.openWebLinksInBrowser, config.onOpenLink, logger)

        val notifications = CodesphereNotifications(engine, queue, launch.state, config.retry, links, scope)

        private val storeLinks = StoreLinks(httpClient, logger, links)

        val promotions = CodespherePromotions(queue, prefs, storeLinks, launch.state, scope, VERSION)

        val moreApps = CodesphereMoreApps(storeLinks, launch.state, scope)

        val prompts = CodespherePrompts(prefs, storeLinks, donation, ::track)

        private var isOpenCounted = false

        var analyticsEnabled: Boolean
            get() = analyticsOff?.not() ?: config.analyticsEnabledByDefault
            set(value) {
                analyticsOff = !value
                scope.launch(serial) {
                    prefs.putString(KEY_ANALYTICS, if (value) "1" else "0")
                    if (!value) {
                        queue.clearAnalytics()
                        queue.flush()
                    }
                }
            }

        suspend fun installId(): String = withContext(serial) { device.installId }

        fun track(name: String, props: Map<String, Any?>): Boolean {
            if (!analyticsEnabled) return false
            if (!features.analytics) {
                logger.log(CodesphereLogger.Level.DEBUG, "track ignored: analytics is turned off for this SDK version", null)
                return false
            }
            return when (val result = EventFactory.create(name, props, clock.now())) {
                is EventFactory.Result.Ok -> {
                    queue.addEvent(result.event)
                    true
                }
                is EventFactory.Result.Invalid -> {
                    logger.log(CodesphereLogger.Level.WARN, "track ignored: ${result.reason}", null)
                    false
                }
            }
        }

        private fun deviceBody(): JsonObject {
            val extra = if (features.push) {
                extensions.fold(emptyMap<String, JsonElement>()) { acc, extension ->
                    acc + guard("launch fields", emptyMap()) { extension.launchFields() }
                }
            } else {
                emptyMap()
            }
            return JsonObject(device.launchBody() + extra)
        }

        override fun getString(key: String): String? = prefs.getString(key)

        override fun putString(key: String, value: String?) = prefs.putString(key, value)

        override suspend fun send(method: HttpMethod, path: String, body: JsonObject, retry: RetryPolicy): ApiResult<JsonObject> =
            engine.execute(method, path, JsonObject.serializer(), body = body, retry = retry)

        override fun openLink(activity: Activity, link: String): Boolean = links.open(activity, link)

        override fun onPushReceived() = notifications.onPushReceived()

        override fun onPushOpened(notificationId: Long) {
            queue.addOpened(notificationId)
            notifications.onPushOpened()
        }

        override fun install(extension: CodesphereExtension) {
            if (extension !in extensions) extensions += extension
        }

        fun start() {
            scope.launch(serial) {
                prefs.warm()
                device.warm()
                if (analyticsOff == null) analyticsOff = prefs.getString(KEY_ANALYTICS)?.let { it == "0" } ?: !config.analyticsEnabledByDefault
                queue.load()
                if (!analyticsEnabled) queue.clearAnalytics()
                tokens.load()
                sessions.recover()
                if (config.debug) {
                    logger.log(
                        CodesphereLogger.Level.INFO,
                        "Codesphere $VERSION debug · ${engine.baseUrl} · install ${device.installId} · app ${device.versionCode} · " +
                            "modules ${extensions.size}" + (if (debuggable) "" else " · bodies hidden (not debuggable)"),
                        null,
                    )
                }
            }
            launch.start()
            scope.launch {
                var last: LaunchPayload? = null
                launch.state.collect { state ->
                    val ready = state as? LaunchState.Ready ?: return@collect
                    if (ready.fromCache || ready.payload === last) return@collect
                    last = ready.payload
                    if (!pushAllowed) return@collect
                    for (extension in extensions) {
                        scope.launch(serial) { extension.onLaunchSucceeded(ready.payload.topics) }
                    }
                }
            }
            (context as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    for (extension in extensions) guard("activity resume", Unit) { extension.onActivityResumed(activity) }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            })
            val observer = object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    scope.launch(serial) {
                        if (!isOpenCounted) {
                            isOpenCounted = true
                            prompts.onAppOpened()
                        }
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
            val register = {
                guard("lifecycle", Unit) { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) register() else Handler(Looper.getMainLooper()).post { register() }
        }

        private fun normalize(url: String) = url.trim().let { if (it.endsWith("/")) it else "$it/" }.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Codesphere: baseUrl is not a valid URL: $url")

        private companion object {
            const val KEY_ANALYTICS = "analytics_enabled"
        }
    }

    private inline fun <T> CodesphereHost.guard(what: String, fallback: T, block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        logger.log(CodesphereLogger.Level.ERROR, "Codesphere: $what failed", e)
        fallback
    }
}
