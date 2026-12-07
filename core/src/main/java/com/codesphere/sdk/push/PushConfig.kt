package com.codesphere.sdk.push

import android.app.Activity
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes

/**
 * Push settings, part of [com.codesphere.sdk.CodesphereConfig].
 *
 * Push needs Firebase in the app (the `google-services` plugin and `google-services.json`). Without
 * it the SDK runs with push off and logs why; everything else works.
 *
 * @param enabled false turns push off in the SDK (no token sync, topics or notifications).
 * @param smallIcon status-bar icon for notifications shown while the app is open. 0 uses the
 *   `com.google.firebase.messaging.default_notification_icon` meta-data, else the app icon. Set the same
 *   meta-data so notifications shown by the system (app in the background) match.
 * @param color accent colour of those notifications; `null` uses the
 *   `com.google.firebase.messaging.default_notification_color` meta-data when set.
 * @param showInForeground show a Codesphere push as a system notification while the app is open (the
 *   system shows it by itself when the app is in the background).
 * @param onOpen called with a notification's deep link when the person taps it (from a push or the
 *   in-app list). Return true when you handled it; false lets the SDK open it: in this app first
 *   (an activity with a matching `VIEW` intent filter), else in the browser for web links.
 */
public class PushConfig(
    public val enabled: Boolean = true,
    @param:DrawableRes public val smallIcon: Int = 0,
    @param:ColorInt public val color: Int? = null,
    public val showInForeground: Boolean = true,
    public val onOpen: ((activity: Activity, link: String) -> Boolean)? = null,
)
