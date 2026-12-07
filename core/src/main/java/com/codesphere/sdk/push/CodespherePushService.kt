package com.codesphere.sdk.push

import com.codesphere.sdk.Codesphere
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * The SDK's FCM service, added to your app by the manifest merger. It passes new tokens and pushes
 * to [Codesphere.push]. To handle your own messages too, extend it (call `super` first), register
 * your subclass, and remove this one from the merged manifest:
 *
 * ```xml
 * <service android:name="com.codesphere.sdk.push.CodespherePushService" tools:node="remove" />
 * ```
 *
 * Only one FCM service per app receives messages.
 */
public open class CodespherePushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        safely { if (Codesphere.isInitialized) Codesphere.push.onNewToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        safely { if (Codesphere.isInitialized) Codesphere.push.handle(message) }
    }

    // This runs on Firebase's thread: an error here would close the app, so it is logged and dropped.
    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            android.util.Log.e("Codesphere", "push not handled", e)
        }
    }
}
