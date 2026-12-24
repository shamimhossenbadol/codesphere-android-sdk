package com.codesphere.sample

import android.app.Application
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.CodesphereConfig
import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.prompt.DonationConfig
import com.codesphere.sdk.push.PushConfig
import com.codesphere.sdk.push.enablePush

class SampleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Codesphere.enableDonation(DonationConfig { bkash = "01700000000"; nagad = "01700000000" })
        if (BuildConfig.CODESPHERE_KEY.isNotBlank()) {
            Codesphere.init(
                this,
                CodesphereConfig(BuildConfig.CODESPHERE_KEY) {
                    baseUrl = BuildConfig.CODESPHERE_BASE_URL
                    logger = CodesphereLogger.Logcat
                    debug = BuildConfig.DEBUG
                    linkSchemes = setOf("codesphere-sample")
                    openWebLinksInBrowser = true
                },
            )
            Codesphere.enablePush(PushConfig())
        }
    }
}
