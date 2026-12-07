package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.SessionState
import com.codesphere.sdk.launch.UpdatePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Persists small values in app-private, never-backed-up storage. */
internal interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

/** Holds the last good launch payload (raw `data` JSON). */
internal interface PayloadStore {
    fun read(): String?
    fun write(json: String)
}

/**
 * Runs `/bootstrap`: shows the cached payload at once, calls on the first foreground and again after
 * 30+ minutes in the background, retries network/5xx with backoff while in the foreground, waits
 * `Retry-After` on 429 and stops for good on `app_archived`.
 */
internal class LaunchController(
    private val scope: CoroutineScope,
    private val call: suspend (JsonObject) -> ApiResult<JsonObject>,
    private val requestBody: () -> JsonObject,
    private val payloadStore: PayloadStore,
    private val prefs: KeyValueStore,
    private val currentVersion: Int,
    private val logger: CodesphereLogger,
    private val now: () -> Long = System::currentTimeMillis,
    private val backoff: RetryPolicy = RetryPolicy(maxAttempts = Int.MAX_VALUE),
    private val onSessionInvalid: () -> Unit = {},
    private val queue: LaunchQueue? = null,
) {
    private val _state = MutableStateFlow<LaunchState>(LaunchState.Loading)
    val state: StateFlow<LaunchState> = _state.asStateFlow()

    val update: StateFlow<UpdatePolicy> = _state
        .map { s -> (s as? LaunchState.Ready)?.let { UpdatePolicy.from(it.payload.config.update, currentVersion) } ?: UpdatePolicy.None }
        .stateIn(scope, SharingStarted.Eagerly, UpdatePolicy.None)

    private val mutex = Mutex()
    private var cachedRaw: JsonObject? = null
    private var job: Job? = null
    @Volatile private var inForeground = false
    private var backgroundedAt: Long? = null
    private var succeededThisProcess = false

    /** Loads the cached payload; call once at init. Does not call the server (the first foreground does). */
    fun start() {
        scope.launch {
            mutex.withLock {
                val raw = runCatching { payloadStore.read()?.let { CodesphereJson.parseToJsonElement(it) as? JsonObject } }
                    .onFailure { logger.log(CodesphereLogger.Level.WARN, "cached launch payload unreadable", it) }
                    .getOrNull()
                if (cachedRaw == null) cachedRaw = raw
                val payload = raw?.let(::decode)
                if (payload != null && _state.value == LaunchState.Loading) {
                    _state.value = LaunchState.Ready(payload, fromCache = true)
                }
                if (isArchived()) _state.value = archivedState()
            }
        }
    }

    /** True when this return to the foreground starts a launch call. */
    @Synchronized
    fun onForeground(): Boolean {
        inForeground = true
        val wentAt = backgroundedAt
        backgroundedAt = null
        val due = !succeededThisProcess || (wentAt != null && now() - wentAt >= RELAUNCH_AFTER_MILLIS)
        if (due) run()
        return due
    }

    @Synchronized
    fun onBackground() {
        inForeground = false
        backgroundedAt = now()
        // Stop retrying in the background; the next foreground starts again.
        if (!succeededThisProcess) job?.cancel()
    }

    /** Calls `/bootstrap` now (e.g. after sign-in or a pull to refresh). */
    @Synchronized
    fun refresh(): Job = run()

    @Synchronized
    private fun run(): Job {
        job?.takeIf { it.isActive }?.let { return it }
        return scope.launch { runUntilDone() }.also { job = it }
    }

    private suspend fun runUntilDone() {
        var attempt = 0
        var splits = 0
        while (scope.isActive) {
            if (isArchived()) {
                _state.value = archivedState()
                return
            }
            val body = mutex.withLock {
                val queued = queue?.prepare() ?: emptyMap()
                JsonObject(requestBody() + queued).withMoreAppsVersion()
            }
            when (val result = call(body)) {
                is ApiResult.Ok -> {
                    // Any 2xx means the server took the batch (or already had it): never send it again.
                    queue?.delivered()
                    onSuccess(result.data)
                    return
                }
                is ApiResult.Err -> {
                    val error = result.error
                    if (error.code == ErrorCode.PAYLOAD_TOO_LARGE && splits++ < MAX_SPLITS && queue?.tooLarge() == true) {
                        logger.log(CodesphereLogger.Level.INFO, "bootstrap body too large: batch split, sending again", null)
                        continue
                    }
                    val wait = when {
                        error.code == ErrorCode.APP_ARCHIVED -> {
                            prefs.putString(KEY_ARCHIVED_UNTIL, (now() + ARCHIVED_RECHECK_MILLIS).toString())
                            null
                        }
                        error.code == ErrorCode.RATE_LIMITED ->
                            (error.retryAfterSeconds ?: 60L).coerceIn(1L, 3_600L) * 1_000
                        error.code.isRetryable -> backoff.delayFor(attempt)
                        else -> null
                    }
                    publishFailure(error)
                    logger.log(
                        CodesphereLogger.Level.WARN,
                        "bootstrap failed: ${error.rawCode}" + (wait?.let { ", retry in ${it}ms" } ?: ""),
                        null,
                    )
                    if (wait == null || !inForeground) return
                    delay(wait)
                    attempt++
                }
            }
        }
    }

    private suspend fun onSuccess(data: JsonObject) {
        mutex.withLock {
            val merged = mergeMoreApps(data, cachedRaw)
            val payload = decode(merged) ?: run {
                publishFailure(ApiError(ErrorCode.INVALID_RESPONSE, ErrorCode.INVALID_RESPONSE.wire, "Unreadable launch payload", 200))
                return
            }
            cachedRaw = merged
            runCatching { payloadStore.write(CodesphereJson.encodeToString(JsonElement.serializer(), merged)) }
                .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not cache the launch payload", it) }
            prefs.putString(KEY_ARCHIVED_UNTIL, null)
            succeededThisProcess = true
            _state.value = LaunchState.Ready(payload, fromCache = false)
            if (payload.config.auth.session == SessionState.INVALID) onSessionInvalid()
        }
    }

    /**
     * A launch payload that came from another call (sign-up, login): use it like a fresh `/bootstrap`
     * answer. The token is never cached with it.
     */
    suspend fun accept(data: JsonObject) = onSuccess(JsonObject(data - "token"))

    /** Changes the cached payload (e.g. the user after a profile edit or sign-out) and republishes it. */
    suspend fun editCached(edit: (JsonObject) -> JsonObject) {
        mutex.withLock {
            val raw = cachedRaw ?: return
            val edited = edit(raw)
            val payload = decode(edited) ?: return
            cachedRaw = edited
            runCatching { payloadStore.write(CodesphereJson.encodeToString(JsonElement.serializer(), edited)) }
                .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not cache the launch payload", it) }
            _state.value = when (val s = _state.value) {
                is LaunchState.Ready -> s.copy(payload = payload)
                else -> LaunchState.Ready(payload, fromCache = true)
            }
        }
    }

    private fun publishFailure(error: ApiError) {
        val cached = cachedRaw?.let(::decode)
        _state.value = when {
            error.code == ErrorCode.APP_ARCHIVED -> LaunchState.Failed(error)
            cached != null -> LaunchState.Ready(cached, fromCache = true, lastError = error)
            else -> LaunchState.Failed(error)
        }
    }

    private fun decode(raw: JsonObject): LaunchPayload? = runCatching {
        CodesphereJson.decodeFromJsonElement(LaunchPayload.serializer(), raw)
    }.onFailure { logger.log(CodesphereLogger.Level.WARN, "launch payload did not decode", it) }.getOrNull()

    private fun JsonObject.withMoreAppsVersion(): JsonObject {
        val version = cachedMoreAppsVersion() ?: return this
        if (containsKey("more_apps_version")) return this
        return JsonObject(this + ("more_apps_version" to JsonPrimitive(version)))
    }

    /** Only claim a version when the cache really holds its list. */
    private fun cachedMoreAppsVersion(): String? {
        val moreApps = cachedRaw?.get("more_apps") as? JsonObject ?: return null
        val items = moreApps["items"]
        if (items == null || items is JsonNull) return null
        return (moreApps["version"] as? JsonPrimitive)?.contentOrNull
    }

    private fun isArchived(): Boolean {
        val until = prefs.getString(KEY_ARCHIVED_UNTIL)?.toLongOrNull() ?: return false
        return now() < until
    }

    private fun archivedState() = LaunchState.Failed(
        ApiError(ErrorCode.APP_ARCHIVED, ErrorCode.APP_ARCHIVED.wire, "This app is retired.", 410),
    )

    internal fun archived(): Boolean = isArchived()

    internal fun markArchived() {
        prefs.putString(KEY_ARCHIVED_UNTIL, (now() + ARCHIVED_RECHECK_MILLIS).toString())
    }

    companion object {
        const val RELAUNCH_AFTER_MILLIS: Long = 30 * 60 * 1_000L
        const val ARCHIVED_RECHECK_MILLIS: Long = 24 * 60 * 60 * 1_000L
        const val KEY_ARCHIVED_UNTIL: String = "archived_until"

        /** 413 splits per launch call: 100 events reach one item in 7 halvings. */
        const val MAX_SPLITS: Int = 12

        /** `more_apps.items: null` means "same as your version": keep the cached list. */
        fun mergeMoreApps(fresh: JsonObject, cached: JsonObject?): JsonObject {
            val freshMore = fresh["more_apps"] as? JsonObject ?: return fresh
            val items = freshMore["items"]
            if (items != null && items !is JsonNull) return fresh
            val cachedMore = cached?.get("more_apps") as? JsonObject ?: return fresh
            val cachedItems = cachedMore["items"]
            if (cachedItems == null || cachedItems is JsonNull) return fresh
            if (cachedMore["version"] != freshMore["version"]) return fresh
            return JsonObject(fresh + ("more_apps" to JsonObject(freshMore + ("items" to cachedItems))))
        }
    }
}
