package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The phone's push service (Firebase in the app, a fake in tests). */
internal interface PushPlatform {
    /** Firebase is set up in the app and push is on in the SDK config. */
    val available: Boolean

    suspend fun token(): String?
    suspend fun subscribe(topic: String): Boolean
    suspend fun unsubscribe(topic: String): Boolean
    fun notificationsEnabled(): Boolean
}

/**
 * Keeps the console's view of this install's push state right (docs/API.md → push):
 *
 * - every launch call carries `fcm_token` and `push_enabled`;
 * - between launches, a new token or a permission change goes out with `PUT /device/push`, once;
 * - topics follow `config.topics` (subscribe new, unsubscribe the ones the SDK added and the console
 *   dropped), and are made again for a new token.
 */
internal class PushController(
    private val platform: PushPlatform,
    private val prefs: KeyValueStore,
    private val engine: HttpEngine,
    private val logger: CodesphereLogger,
    /** True once the console knows this install (a launch call succeeded); before that a PUT is a 404. */
    private val deviceKnown: () -> Boolean,
) {
    private val mutex = Mutex()
    private val _token = MutableStateFlow(if (platform.available) prefs.getString(KEY_TOKEN) else null)
    private val _enabled = MutableStateFlow(platform.notificationsEnabled())

    /** Last state put into a launch body; becomes the synced state when that launch succeeds. */
    @Volatile private var sentWithLaunch: String? = null

    val token: StateFlow<String?> = _token.asStateFlow()
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    val available: Boolean get() = platform.available

    /** `fcm_token` and `push_enabled` for a launch, sign-up or login body. */
    fun launchFields(): JsonObject {
        val enabled = platform.notificationsEnabled().also { _enabled.value = it }
        val token = _token.value
        sentWithLaunch = state(token, enabled)
        return buildJsonObject {
            if (token != null) put("fcm_token", token)
            put("push_enabled", enabled)
        }
    }

    /** Asks Firebase for the token (it may be new after a reinstall or a restore) and syncs it. */
    suspend fun refreshToken() {
        if (!platform.available) return
        val fresh = runCatching { platform.token() }
            .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not get the FCM token", it) }
            .getOrNull()?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TOKEN } ?: return
        onNewToken(fresh)
    }

    /** From `FirebaseMessagingService.onNewToken` or [refreshToken]. */
    suspend fun onNewToken(token: String) {
        if (!platform.available) return
        val clean = token.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TOKEN } ?: return
        if (clean != _token.value) {
            prefs.putString(KEY_TOKEN, clean)
            _token.value = clean
        }
        sync()
    }

    /** A launch call that carried [launchFields] succeeded: the console has that state now. */
    suspend fun onLaunchSucceeded(topics: List<String>) {
        sentWithLaunch?.let { prefs.putString(KEY_SYNCED, it) }
        sync()
        syncTopics(topics)
    }

    /**
     * Sends the push state when it differs from what the console has (permission changed, new token).
     * Cheap when nothing changed: no request.
     */
    suspend fun sync() = mutex.withLock {
        val enabled = platform.notificationsEnabled()
        _enabled.value = enabled
        val token = _token.value
        val want = state(token, enabled)
        if (want == prefs.getString(KEY_SYNCED) || !deviceKnown()) return@withLock
        val body = buildJsonObject {
            if (token != null) put("fcm_token", token)
            put("push_enabled", enabled)
        }
        when (val r = engine.execute(HttpMethod.PUT, "device/push", JsonObject.serializer(), body = body, retry = SYNC_RETRY)) {
            is ApiResult.Ok -> prefs.putString(KEY_SYNCED, want)
            // Not known yet: the next launch call carries the state.
            is ApiResult.Err -> if (r.error.code != ErrorCode.NOT_FOUND) {
                logger.log(CodesphereLogger.Level.WARN, "push state not sent: ${r.error.rawCode} (the next launch sends it)", null)
            }
        }
    }

    /** Subscribes to [topics] for the current token and drops topics the console no longer lists. */
    suspend fun syncTopics(topics: List<String>) = mutex.withLock {
        if (!platform.available) return@withLock
        val token = _token.value ?: return@withLock
        val wanted = topics.filter { TOPIC.matches(it) }.toSet()
        val saved = prefs.getString(KEY_TOPICS)?.split('\n')
        // Subscriptions belong to a token: after a new token make them all again.
        val have = if (saved?.firstOrNull() == token) saved.drop(1).filter { it.isNotEmpty() }.toMutableSet() else mutableSetOf()
        val before = have.toSet()
        for (topic in wanted - have) if (platform.subscribe(topic)) have += topic
        for (topic in have - wanted) if (platform.unsubscribe(topic)) have -= topic
        if (have != before || saved?.firstOrNull() != token) {
            prefs.putString(KEY_TOPICS, (listOf(token) + have.sorted()).joinToString("\n"))
        }
    }

    private fun state(token: String?, enabled: Boolean) = "${token.orEmpty()}|$enabled"

    internal companion object {
        const val KEY_TOKEN = "push_token"
        const val KEY_SYNCED = "push_synced"
        const val KEY_TOPICS = "push_topics"
        const val MAX_TOKEN = 255

        /** FCM topic names. */
        val TOPIC = Regex("^[a-zA-Z0-9-_.~%]{1,900}$")

        /** A few quick tries; anything left goes with the next launch call. */
        val SYNC_RETRY = RetryPolicy(maxAttempts = 3, maxDelayMillis = 8_000, maxRetryAfterMillis = 0)
    }
}
