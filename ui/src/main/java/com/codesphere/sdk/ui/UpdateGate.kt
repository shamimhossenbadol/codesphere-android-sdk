package com.codesphere.sdk.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.launch.UpdatePolicy

@Composable
public fun UpdateGate(
    modifier: Modifier = Modifier,
    texts: UpdateTexts = UpdateTexts(),
    snoozeHours: Int = 72,
    content: @Composable () -> Unit,
) {
    val policy by Codesphere.update.collectAsStateWithLifecycle()
    UpdateGate(policy = policy, modifier = modifier, texts = texts, snoozeHours = snoozeHours, content = content)
}

@Composable
public fun UpdateGate(
    policy: UpdatePolicy,
    modifier: Modifier = Modifier,
    texts: UpdateTexts = UpdateTexts(),
    snoozeHours: Int = 72,
    onUpdate: (storeUrl: String?) -> Unit = rememberStoreOpener(),
    content: @Composable () -> Unit,
) {
    val blocked = policy is UpdatePolicy.Force
    AnimatedContent(
        targetState = blocked,
        transitionSpec = {
            fadeIn(CodesphereMotion.soft(CodesphereMotion.SLOW_MILLIS)) togetherWith fadeOut(CodesphereMotion.exit())
        },
        label = "UpdateGate",
        modifier = modifier,
    ) { isBlocked ->
        if (isBlocked) {
            val force = policy as? UpdatePolicy.Force
            val activity = LocalContext.current.findActivity()
            BackHandler { activity?.finish() }
            ForceUpdateScreen(onUpdate = { onUpdate(force?.storeUrl) }, texts = texts)
        } else {
            content()
        }
    }

    val soft = policy as? UpdatePolicy.Soft
    val context = LocalContext.current
    val inPreview = LocalInspectionMode.current
    var hiddenThisSession by rememberSaveable(soft?.latestVersion) { mutableStateOf(false) }
    var snoozed by remember(soft?.latestVersion) { mutableStateOf(true) }
    LaunchedEffect(soft?.latestVersion) {
        snoozed = soft != null && !inPreview && UpdateSnooze.isSnoozed(context, soft.latestVersion)
    }
    val asksForUpdate = soft != null && !hiddenThisSession && !snoozed
    SoftUpdateDialog(
        visible = asksForUpdate,
        onUpdate = {
            hiddenThisSession = true
            onUpdate(soft?.storeUrl)
        },
        onLater = {
            hiddenThisSession = true
            if (!inPreview) UpdateSnooze.snooze(context, soft?.latestVersion, snoozeHours)
        },
        texts = texts,
    )
    if (!inPreview) Prompts(enabled = !blocked && !asksForUpdate)
}

@Composable
public fun rememberStoreOpener(): (String?) -> Unit {
    val context = LocalContext.current
    return remember(context) { { url -> openStore(context, url) } }
}

internal class StoreTarget(val uri: String, val packageName: String?)

internal fun storeTargets(storeUrl: String?, appPackage: String): List<StoreTarget> {
    val url = storeUrl?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") || it.startsWith("market://") }
    val isPlay = url == null || url.contains("play.google.com/store/apps/details") || url.startsWith("market://")
    return buildList {
        if (isPlay) {
            val id = url?.let { PLAY_ID.find(it)?.groupValues?.get(1) } ?: appPackage
            add(StoreTarget("market://details?id=$id", PLAY_STORE))
        }
        add(StoreTarget(url ?: "https://play.google.com/store/apps/details?id=$appPackage", null))
    }
}

private val PLAY_ID = Regex("[?&]id=([A-Za-z0-9_.]+)")
private const val PLAY_STORE = "com.android.vending"

internal fun openStore(context: Context, storeUrl: String?) {
    val attempts = storeTargets(storeUrl, context.packageName).map { target ->
        Intent(Intent.ACTION_VIEW, target.uri.toUri()).apply { target.packageName?.let(::setPackage) }
    }
    for (intent in attempts) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {

        }
    }
}

internal object UpdateSnooze {
    private const val PREFS = "codesphere_ui"

    fun isSnoozed(context: Context, version: Int?): Boolean {
        val until = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key(version), 0L)
        return System.currentTimeMillis() < until
    }

    fun snooze(context: Context, version: Int?, hours: Int) {
        if (hours <= 0) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putLong(key(version), System.currentTimeMillis() + hours * 3_600_000L)
        }
    }

    private fun key(version: Int?) = "soft_update_snoozed_until_${version ?: "any"}"
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
