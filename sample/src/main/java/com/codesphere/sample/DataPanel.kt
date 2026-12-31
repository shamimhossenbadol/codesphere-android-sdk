package com.codesphere.sample

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.intl.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.push.push
import java.util.TimeZone

@Composable
internal fun DataPanel(installId: String) {
    val token by Codesphere.push.token.collectAsStateWithLifecycle()
    val allowed by Codesphere.push.notificationsEnabled.collectAsStateWithLifecycle()
    val user by Codesphere.auth.user.collectAsStateWithLifecycle()
    val rows = listOf(
        "Install id" to installId,
        "Android ID" to "Sent, stored scrambled",
        "Phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Android version" to Build.VERSION.RELEASE,
        "App version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "SDK version" to Codesphere.VERSION,
        "Language" to Locale.current.toLanguageTag(),
        "Time zone" to TimeZone.getDefault().id,
        "Push token" to if (token == null) "None yet" else "Sent",
        "Notifications" to if (allowed) "Allowed" else "Not allowed",
        "Visits" to "Start and length",
        "Notifications read" to "Reads and taps",
        "Promotions" to "Views, taps, closes",
        "Account" to if (user == null) "Not signed in" else "Email and profile",
    )
    Panel(R.drawable.ic_shield, "Data sent to the console") {
        rows.forEach { (label, value) -> InfoRow(label, value) }
        Note("The server adds the country. No location, contacts, screens visited or taps inside the app.")
    }
}
