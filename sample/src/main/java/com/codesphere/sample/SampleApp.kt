package com.codesphere.sample

import android.app.Application
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.CodesphereConfig
import com.codesphere.sdk.CodesphereLogger

class SampleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.CODESPHERE_KEY.isNotBlank()) {
            Codesphere.init(
                this,
                CodesphereConfig(
                    apiKey = BuildConfig.CODESPHERE_KEY,
                    baseUrl = BuildConfig.CODESPHERE_BASE_URL,
                    logger = CodesphereLogger.Logcat,
                    debug = BuildConfig.DEBUG, // every request and answer in Logcat (tag:Codesphere)
                ),
            )
        }
    }
}
