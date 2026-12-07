package com.codesphere.sdk.internal

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.codesphere.sdk.Codesphere

/**
 * Invisible step between a notification the SDK showed (app open) and the app: reports the tap,
 * opens the deep link or brings the app to the front, and closes. Taps on notifications the system
 * showed (app in the background) go to the launcher activity instead and are handled there.
 */
internal class PushOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val linkOpened = Codesphere.handleOwnPushTap(this, intent)
            if (!linkOpened) {
                packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                    // Like tapping the app icon: resumes the running task instead of restarting it.
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    runCatching { startActivity(launch) }
                }
            }
        }
        finish()
    }
}
