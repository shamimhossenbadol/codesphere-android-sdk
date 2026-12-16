package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.SessionState
import com.codesphere.sdk.launch.UpdatePolicy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.random.Random

internal class LaunchController(
    private val scope: CoroutineScope,
    private val call: suspend (JsonObject) -> ApiResult<JsonObject>,
    private val requestBody: () -> JsonObject,
    private val payloadStore: PayloadStore,
    private val currentVersion: () -> Int,
    private val logger: CodesphereLogger,
    private val now: () -> Long = System::currentTimeMillis,
    private val backoff: RetryPolicy = RetryPolicy(maxAttempts = Int.MAX_VALUE),
    private val onSessionInvalid: suspend () -> Unit = {},
    private val queue: LaunchQueue? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val random: Random = Random.Default,
) {
    private val decoder = LaunchDecoder(logger)
    private val _state = MutableStateFlow<LaunchState>(LaunchState.Loading)
    val state: StateFlow<LaunchState> = _state.asStateFlow()

    val update: StateFlow<UpdatePolicy> = _state
        .map { s -> (s as? LaunchState.Ready)?.let { UpdatePolicy.from(it.payload.update, currentVersion()) } ?: UpdatePolicy.None }
        .stateIn(scope, SharingStarted.Eagerly, UpdatePolicy.None)

    private val mutex = Mutex()
    private var cachedRaw: JsonObject? = null
    private var job: Job? = null

    @Volatile private var inForeground = false

    @Volatile private var archivedUntil = 0L
    private var backgroundedAt: Long? = null
    private var succeededThisProcess = false

    fun start() {
        scope.launch {
            mutex.withLock {
                val raw = runCatching { payloadStore.read()?.let { CodesphereJson.parseToJsonElement(it) as? JsonObject } }
                    .onFailure { logger.log(CodesphereLogger.Level.WARN, "cached launch payload unreadable", it) }
                    .getOrNull()
                if (cachedRaw == null) cachedRaw = raw
                if (raw != null && _state.value == LaunchState.Loading) {
                    _state.value = LaunchState.Ready(decoder.decode(raw), fromCache = true)
                }
            }
        }
    }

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
        if (!succeededThisProcess) job?.cancel()
    }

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
            if (archived()) {
                _state.value = archivedState()
                val wait = archivedUntil - now()
                if (!inForeground || wait <= 0) return
                delay(wait)
                continue
            }
            val body = mutex.withLock {
                val queued = queue?.prepare() ?: emptyMap()
                JsonObject(requestBody() + queued).withMoreAppsVersion()
            }
            when (val result = call(body)) {
                is ApiResult.Ok -> {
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
                    val retryAfter = error.retryAfterSeconds?.coerceIn(1L, 3_600L)?.times(1_000)
                    val wait = when {
                        error.code == ErrorCode.APP_ARCHIVED -> {
                            markArchived()
                            archivedUntil - now()
                        }
                        error.isRateLimited -> jitter(retryAfter ?: 60_000L)
                        error.isUnavailable && retryAfter != null -> jitter(retryAfter)
                        error.isRetryable -> backoff.delayFor(attempt)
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
        val payload = mutex.withLock {
            val merged = mergeMoreApps(data, cachedRaw)
            val payload = decoder.decode(merged)
            cachedRaw = merged
            save(merged)
            archivedUntil = 0L
            succeededThisProcess = true
            _state.value = LaunchState.Ready(payload, fromCache = false)
            payload
        }
        if (payload.auth.session == SessionState.INVALID) onSessionInvalid()
    }

    suspend fun accept(data: JsonObject) = withContext(io) { onSuccess(JsonObject(data - "token")) }

    suspend fun editCached(edit: (JsonObject) -> JsonObject) {
        withContext(io) {
            mutex.withLock {
                val raw = cachedRaw ?: return@withLock
                val edited = edit(raw)
                val payload = decoder.decode(edited)
                cachedRaw = edited
                save(edited)
                _state.value = when (val s = _state.value) {
                    is LaunchState.Ready -> LaunchState.Ready(payload, s.fromCache, s.lastError)
                    else -> LaunchState.Ready(payload, fromCache = true)
                }
            }
        }
    }

    private fun save(raw: JsonObject) {
        runCatching { payloadStore.write(CodesphereJson.encodeToString(JsonElement.serializer(), raw)) }
            .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not cache the launch payload", it) }
    }

    private fun publishFailure(error: ApiError) {
        val cached = cachedRaw?.let(decoder::decode)
        _state.value = when {
            error.code == ErrorCode.APP_ARCHIVED -> LaunchState.Failed(error)
            cached != null -> LaunchState.Ready(cached, fromCache = true, lastError = error)
            else -> LaunchState.Failed(error)
        }
    }

    private fun jitter(millis: Long): Long = millis + random.nextLong(millis / 5 + 1)

    private fun JsonObject.withMoreAppsVersion(): JsonObject {
        val version = cachedMoreAppsVersion() ?: return this
        if (containsKey("more_apps_version")) return this
        return JsonObject(this + ("more_apps_version" to JsonPrimitive(version)))
    }

    private fun cachedMoreAppsVersion(): String? {
        val moreApps = cachedRaw?.get("more_apps") as? JsonObject ?: return null
        val items = moreApps["items"]
        if (items == null || items is JsonNull) return null
        return (moreApps["version"] as? JsonPrimitive)?.contentOrNull
    }

    private fun archivedState() = LaunchState.Failed(ApiError.local(ErrorCode.APP_ARCHIVED, "This app is retired.", 410))

    fun archived(): Boolean = now() < archivedUntil

    fun archivedError(): ApiError? =
        if (archived()) ApiError.local(ErrorCode.APP_ARCHIVED, "This app is retired; calls are paused.", 410) else null

    fun markArchived() {
        val spread = (ARCHIVED_RECHECK_MILLIS * ARCHIVED_JITTER).toLong()
        archivedUntil = now() + ARCHIVED_RECHECK_MILLIS - spread + random.nextLong(2 * spread + 1)
    }

    companion object {
        const val RELAUNCH_AFTER_MILLIS: Long = 30 * 60 * 1_000L
        const val ARCHIVED_RECHECK_MILLIS: Long = 60 * 60 * 1_000L
        const val ARCHIVED_JITTER: Double = 0.2
        const val MAX_SPLITS: Int = 12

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
