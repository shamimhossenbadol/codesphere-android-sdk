package com.codesphere.sdk.push

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.codesphere.sdk.internal.NotificationPoster
import com.codesphere.sdk.internal.PushContent
import com.codesphere.sdk.internal.PushController
import com.codesphere.sdk.internal.PushOpen
import com.codesphere.sdk.internal.PushOpens
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.resume

public class CodespherePush internal constructor(
    context: Context,
    private val controller: PushController,
    private val poster: NotificationPoster,
    private val opens: PushOpens,
    private val config: PushConfig,
    private val onReceived: () -> Unit,
    private val scope: CoroutineScope,
) {
    private val app = context.applicationContext

    public val isAvailable: Boolean get() = controller.available

    public val token: StateFlow<String?> get() = controller.token

    public val notificationsEnabled: StateFlow<Boolean> get() = controller.enabled

    public val needsPermission: Boolean
        get() = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    public suspend fun requestPermission(activity: ComponentActivity): Boolean {
        if (needsPermission) {
            withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { cont ->
                    var launcher: ActivityResultLauncher<String>? = null
                    launcher = activity.activityResultRegistry.register(
                        "codesphere_push_permission_" + UUID.randomUUID(),
                        ActivityResultContracts.RequestPermission(),
                    ) { granted ->
                        launcher?.unregister()
                        if (cont.isActive) cont.resume(granted)
                    }
                    cont.invokeOnCancellation { launcher.unregister() }
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        controller.sync()
        return controller.enabled.value
    }

    public fun onNewToken(token: String) {
        scope.launch { controller.onNewToken(token) }
    }

    public fun handle(message: RemoteMessage): Boolean {
        if (!config.enabled) return false
        val data = message.data
        val open = PushOpen.from { data[it] } ?: return false
        val key = message.messageId ?: open.key
        onReceived()
        val notification = message.notification
        if (config.showInForeground && isAvailable && notification != null) {
            val title = notification.title?.takeIf { it.isNotBlank() } ?: return true
            runCatching {
                poster.show(
                    PushContent(
                        open = open.copy(key = key),
                        title = title,
                        body = notification.body,
                        imageUrl = notification.imageUrl?.toString(),
                        channelId = notification.channelId,
                    ),
                )
            }
        }
        return true
    }

    public fun handleIntent(activity: Activity, intent: Intent?): Boolean = opens.handle(activity, intent)
}
