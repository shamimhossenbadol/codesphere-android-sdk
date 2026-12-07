package com.codesphere.sdk.internal

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.codesphere.sdk.BuildConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Identity and device facts the console needs on every call. */
internal class DeviceInfo(context: Context, private val prefs: KeyValueStore) {
    private val app = context.applicationContext

    val versionCode: Int
    val versionName: String?

    init {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                app.packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
        }.getOrNull()
        versionCode = info?.let { PackageInfoCompat.getLongVersionCode(it).toInt() } ?: 0
        versionName = info?.versionName
    }

    /** UUID made on first launch and kept for this install (never backed up). */
    val installId: String by lazy {
        prefs.getString(KEY_INSTALL_ID)?.takeIf { isUuid(it) }
            ?: UUID.randomUUID().toString().also { prefs.putString(KEY_INSTALL_ID, it) }
    }

    /** `ANDROID_ID` when it fits the console's format (8–64 of `A–Z a–z 0–9 -`); only a hash is stored. */
    val deviceId: String? by lazy { readAndroidId()?.takeIf { DEVICE_ID.matches(it) } }

    // ANDROID_ID is app-signing-key scoped and resets on factory reset; the console stores only a salted
    // hash to spot reinstalls (ADR-016). No advertising use.
    @SuppressLint("HardwareIds")
    private fun readAndroidId(): String? =
        runCatching { Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID) }.getOrNull()

    fun headers(): Map<String, String> = buildMap {
        put("X-Install-Id", installId)
        put("X-App-Version", versionCode.toString())
        put("X-Platform", "android")
        put("X-Sdk-Version", BuildConfig.SDK_VERSION)
        deviceId?.let { put("X-Device-Id", it) }
        put("Accept-Language", Locale.getDefault().toLanguageTag())
    }

    /**
     * Device facts for `/bootstrap`. The console validates these strictly (a value over its limit or
     * blank fails the whole call), so each is trimmed to its limit and left out when blank.
     */
    fun launchBody(): JsonObject = buildJsonObject {
        text("app_version_name", versionName, 30)
        text("os_version", Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(), 30)
        text("device_model", Build.MODEL, 100)
        text("manufacturer", Build.MANUFACTURER, 60)
        text("locale", Locale.getDefault().toLanguageTag(), 20)
        text("timezone", TimeZone.getDefault().id, 40)
        put("push_enabled", NotificationManagerCompat.from(app).areNotificationsEnabled())
    }

    val userAgent: String
        get() = "codesphere-android/${BuildConfig.SDK_VERSION} (${app.packageName} $versionCode; Android ${Build.VERSION.SDK_INT})"

    internal companion object {
        /** Puts [value] trimmed and cut to [max] characters; skips it when blank. */
        fun JsonObjectBuilder.text(key: String, value: String?, max: Int) {
            val clean = value?.trim()?.take(max)?.trim()
            if (!clean.isNullOrEmpty()) put(key, clean)
        }

        private const val KEY_INSTALL_ID = "install_id"
        val DEVICE_ID = Regex("^[A-Za-z0-9-]{8,64}$")

        fun isUuid(value: String) = runCatching { UUID.fromString(value) }.isSuccess
    }
}
