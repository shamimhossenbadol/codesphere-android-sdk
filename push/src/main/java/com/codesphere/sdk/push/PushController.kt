package com.codesphere.sdk.push

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.api.RetryPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal sealed interface SyncResult {
    data object Sent : SyncResult
    data object DeviceUnknown : SyncResult
    class Failed(val code: String) : SyncResult
}

internal interface PushPlatform {
    val available: Boolean

    suspend fun token(): String?
    suspend fun subscribe(topic: String): Boolean
    suspend fun unsubscribe(topic: String): Boolean
    fun notificationsEnabled(): Boolean
}

internal class PushController(
    private val platform: PushPlatform,
    private val prefs: PushPrefs,
    private val send: suspend (JsonObject) -> SyncResult,
    private val logger: CodesphereLogger,
    private val deviceKnown: () -> Boolean,
    private val allowed: () -> Boolean = { true },
) {
    private val mutex = Mutex()
    private val _token = MutableStateFlow(if (platform.available) prefs.getString(KEY_TOKEN) else null)
    private val _enabled = MutableStateFlow(platform.notificationsEnabled())

    @Volatile private var sentWithLaunch: String? = null

    val token: StateFlow<String?> = _token.asStateFlow()
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    val available: Boolean get() = platform.available

    fun launchFields(): JsonObject {
        val enabled = platform.notificationsEnabled().also { _enabled.value = it }
        val token = _token.value
        sentWithLaunch = state(token, enabled)
        return buildJsonObject {
            if (token != null) put("fcm_token", token)
            put("push_enabled", enabled)
        }
    }

    suspend fun refreshToken() {
        if (!platform.available) return
        val fresh = runCatching { platform.token() }
            .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not get the FCM token", it) }
            .getOrNull()?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TOKEN } ?: return
        onNewToken(fresh)
    }

    suspend fun onNewToken(token: String) {
        if (!platform.available) return
        val clean = token.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TOKEN } ?: return
        if (clean != _token.value) {
            prefs.putString(KEY_TOKEN, clean)
            _token.value = clean
        }
        sync()
    }

    suspend fun onLaunchSucceeded(topics: List<String>) {
        sentWithLaunch?.let { prefs.putString(KEY_SYNCED, it) }
        sync()
        syncTopics(topics)
    }

    suspend fun sync() = mutex.withLock {
        val enabled = platform.notificationsEnabled()
        _enabled.value = enabled
        val token = _token.value
        val want = state(token, enabled)
        if (!allowed() || want == prefs.getString(KEY_SYNCED) || !deviceKnown()) return@withLock
        val body = buildJsonObject {
            if (token != null) put("fcm_token", token)
            put("push_enabled", enabled)
        }
        when (val sent = send(body)) {
            SyncResult.Sent -> prefs.putString(KEY_SYNCED, want)
            SyncResult.DeviceUnknown -> Unit
            is SyncResult.Failed -> logger.log(CodesphereLogger.Level.WARN, "push state not sent: ${sent.code} (the next launch sends it)", null)
        }
    }

    suspend fun syncTopics(topics: List<String>) = mutex.withLock {
        if (!platform.available || !allowed()) return@withLock
        val token = _token.value ?: return@withLock
        val wanted = topics.filter { TOPIC.matches(it) }.toSet()
        val saved = prefs.getString(KEY_TOPICS)?.split('\n')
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

        val TOPIC = Regex("^[a-zA-Z0-9-_.~%]{1,900}$")

        val SYNC_RETRY = RetryPolicy(maxAttempts = 3, maxDelayMillis = 8_000, maxRetryAfterMillis = 0)
    }
}
