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

/**
 * Push notifications (docs/API.md → push). With Firebase set up in the app this is automatic: the
 * SDK syncs the FCM token, subscribes to the console's topics, creates the `general` channel, shows
 * pushes that arrive while the app is open and reports taps. Ask for the Android 13+ permission with
 * [requestPermission] at a moment that makes sense in your app.
 *
 * Apps with their own `FirebaseMessagingService`: remove the SDK's service in your manifest
 * (`tools:node="remove"` on `com.codesphere.sdk.push.CodespherePushService`) and call [onNewToken]
 * and [handle] from yours.
 */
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

    /** Firebase is set up in the app and push is on in [PushConfig]. */
    public val isAvailable: Boolean get() = controller.available

    /** This install's FCM token, once Firebase gave one. */
    public val token: StateFlow<String?> get() = controller.token

    /** Whether this app may show notifications (permission granted and not blocked in settings). */
    public val notificationsEnabled: StateFlow<Boolean> get() = controller.enabled

    /** True on Android 13+ while the notification permission has not been granted. */
    public val needsPermission: Boolean
        get() = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /**
     * Asks for the notification permission (Android 13+) and reports the answer to the console.
     * Returns whether notifications can be shown. Below Android 13 it only reports the current state.
     * Call it from a started activity, e.g. after explaining what the notifications are for.
     */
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

    /** For apps with their own `FirebaseMessagingService.onNewToken`. */
    public fun onNewToken(token: String) {
        scope.launch { controller.onNewToken(token) }
    }

    /**
     * For apps with their own `FirebaseMessagingService.onMessageReceived`. Returns true when [message]
     * was a Codesphere push (then the SDK showed it, when [PushConfig.showInForeground] is on).
     */
    public fun handle(message: RemoteMessage): Boolean {
        if (!config.enabled) return false
        val data = message.data
        val open = PushOpen.from { data[it] } ?: return false
        val key = message.messageId ?: open.key
        onReceived()
        val notification = message.notification
        if (config.showInForeground && isAvailable && notification != null) {
            val title = notification.title?.takeIf { it.isNotBlank() } ?: return true
            // Never let showing it break the caller (often Firebase's thread).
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

    /**
     * Handles a push tap in [intent]. The SDK does this by itself when an activity resumes; call it from
     * `onNewIntent` only if your activity does not pass the new intent to `setIntent`.
     */
    public fun handleIntent(activity: Activity, intent: Intent?): Boolean = opens.handle(activity, intent)
}
