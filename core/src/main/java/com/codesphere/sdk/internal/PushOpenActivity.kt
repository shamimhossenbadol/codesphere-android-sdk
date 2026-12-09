package com.codesphere.sdk.internal

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.codesphere.sdk.Codesphere

internal class PushOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val linkOpened = Codesphere.handleOwnPushTap(this, intent)
            if (!linkOpened) {
                packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    runCatching { startActivity(launch) }
                }
            }
        }
        finish()
    }
}
