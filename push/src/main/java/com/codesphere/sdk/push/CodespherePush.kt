@file:OptIn(InternalCodesphereApi::class)

package com.codesphere.sdk.push

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.codesphere.sdk.InternalCodesphereApi
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.resume

public class CodespherePush internal constructor(private val runtime: PushRuntime?) {
    public val isAvailable: Boolean get() = runtime?.controller?.available ?: false

    public val token: StateFlow<String?> get() = runtime?.controller?.token ?: NO_TOKEN

    public val notificationsEnabled: StateFlow<Boolean> get() = runtime?.controller?.enabled ?: NOT_ENABLED

    public val needsPermission: Boolean
        get() {
            val context = runtime?.host?.context ?: return false
            return Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        }

    public suspend fun requestPermission(activity: ComponentActivity): Boolean {
        val current = runtime ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && needsPermission) {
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
        withContext(current.host.serial) { current.controller.sync() }
        return current.controller.enabled.value
    }

    public fun onNewToken(token: String) {
        runtime?.onNewToken(token)
    }

    public fun handle(message: RemoteMessage): Boolean = runtime?.handle(message) ?: false

    public fun handleIntent(activity: Activity, intent: Intent?): Boolean = runtime?.opens?.handle(activity, intent) ?: false

    private companion object {
        val NO_TOKEN: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()
        val NOT_ENABLED: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    }
}
