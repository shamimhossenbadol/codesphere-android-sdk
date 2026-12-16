package com.codesphere.sdk.push

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log

internal class PushOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            try {
                val linkOpened = PushRuntime.current?.opens?.handleOwnTap(this, intent) ?: false
                if (!linkOpened) {
                    packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                        startActivity(launch)
                    }
                }
            } catch (e: RuntimeException) {
                Log.e("Codesphere", "push tap not handled", e)
            }
        }
        finish()
    }
}
