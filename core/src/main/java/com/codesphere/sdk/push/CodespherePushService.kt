package com.codesphere.sdk.push

import com.codesphere.sdk.Codesphere
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

public open class CodespherePushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        safely { if (Codesphere.isInitialized) Codesphere.push.onNewToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        safely { if (Codesphere.isInitialized) Codesphere.push.handle(message) }
    }

    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            android.util.Log.e("Codesphere", "push not handled", e)
        }
    }
}
