@file:OptIn(InternalCodesphereApi::class)

package com.codesphere.sdk.push

import android.app.Activity
import com.codesphere.sdk.CodesphereExtension
import com.codesphere.sdk.CodesphereHost
import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.InternalCodesphereApi
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.HttpMethod
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.security.SecureRandom

internal class PushRuntime(
    val host: CodesphereHost,
    private val config: PushConfig,
    platform: PushPlatform = FirebasePlatform(host.context, host.logger),
) : CodesphereExtension {
    private val prefs = object : PushPrefs {
        override fun getString(key: String): String? = host.getString(key)
        override fun putString(key: String, value: String?) = host.putString(key, value)
    }

    private val secret: String by lazy {
        prefs.getString(KEY_SECRET)?.takeIf { it.length == SECRET_CHARS } ?: newSecret().also { prefs.putString(KEY_SECRET, it) }
    }

    val controller = PushController(
        platform = platform,
        prefs = prefs,
        send = { body ->
            when (val result = host.send(HttpMethod.PUT, "device/push", body, PushController.SYNC_RETRY)) {
                is ApiResult.Ok -> SyncResult.Sent
                is ApiResult.Err -> if (result.error.code == ErrorCode.NOT_FOUND) SyncResult.DeviceUnknown else SyncResult.Failed(result.error.rawCode)
            }
        },
        logger = host.logger,
        deviceKnown = { host.deviceKnown },
        allowed = { host.pushAllowed },
    )

    private val poster = NotificationPoster(host.context, config, host.httpClient, host.logger) { secret }

    val opens = PushOpens(
        prefs = prefs,
        secret = { secret },
        openLink = host::openLink,
        onOpened = host::onPushOpened,
    )

    fun start() {
        if (!controller.available) return
        host.scope.launch(host.serial) {
            secret
            runCatching { poster.ensureChannel() }
                .onFailure { host.logger.log(CodesphereLogger.Level.WARN, "notification channel not created", it) }
        }
        host.scope.launch { controller.refreshToken() }
    }

    fun onNewToken(token: String) {
        host.scope.launch(host.serial) { controller.onNewToken(token) }
    }

    fun handle(message: RemoteMessage): Boolean {
        val data = message.data
        val open = PushOpen.fromData({ data[it] }, message.messageId) ?: return false
        host.onPushReceived()
        if (!host.pushAllowed || !config.showInForeground || !controller.available) return true
        val notification = message.notification ?: return true
        val title = notification.title?.takeIf { it.isNotBlank() } ?: return true
        runCatching {
            poster.show(
                PushContent(
                    open = open,
                    title = title,
                    body = notification.body,
                    imageUrl = notification.imageUrl?.toString(),
                    channelId = notification.channelId,
                ),
            )
        }.onFailure { host.logger.log(CodesphereLogger.Level.ERROR, "push not shown", it) }
        return true
    }

    override fun launchFields(): JsonObject = controller.launchFields()

    override suspend fun onLaunchSucceeded(topics: List<String>) = controller.onLaunchSucceeded(topics)

    override fun onActivityResumed(activity: Activity) {
        if (activity !is PushOpenActivity) opens.handle(activity, activity.intent)
        host.scope.launch(host.serial) { controller.sync() }
    }

    private fun newSecret(): String {
        val bytes = ByteArray(SECRET_CHARS / 2).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEY_SECRET = "push_open_secret"
        private const val SECRET_CHARS = 32

        @Volatile
        var current: PushRuntime? = null
    }
}
