package com.codesphere.sdk.internal

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.codesphere.sdk.CodesphereLogger
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Firebase Cloud Messaging, when the app has Firebase set up. */
internal class FirebasePlatform(
    context: Context,
    enabledInConfig: Boolean,
    private val logger: CodesphereLogger,
) : PushPlatform {
    private val app = context.applicationContext

    override val available: Boolean = enabledInConfig && run {
        val ready = runCatching { FirebaseApp.getApps(app).isNotEmpty() }.getOrDefault(false)
        if (!ready) {
            logger.log(
                CodesphereLogger.Level.WARN,
                "push is off: Firebase is not set up in this app (apply the google-services plugin and add google-services.json)",
                null,
            )
        }
        ready
    }

    override suspend fun token(): String? = withTimeoutOrNull(TIMEOUT_MILLIS) {
        FirebaseMessaging.getInstance().token.await()
    }

    override suspend fun subscribe(topic: String): Boolean = topicCall("subscribe to $topic") {
        FirebaseMessaging.getInstance().subscribeToTopic(topic)
    }

    override suspend fun unsubscribe(topic: String): Boolean = topicCall("unsubscribe from $topic") {
        FirebaseMessaging.getInstance().unsubscribeFromTopic(topic)
    }

    override fun notificationsEnabled(): Boolean = NotificationManagerCompat.from(app).areNotificationsEnabled()

    private suspend fun topicCall(what: String, call: () -> Task<Void>): Boolean {
        // Task<Void> completes with a null result: map success to true.
        val done = runCatching { withTimeoutOrNull(TIMEOUT_MILLIS) { call().await(); true } ?: false }
            .getOrElse { error ->
                logger.log(CodesphereLogger.Level.WARN, "could not $what", error)
                false
            }
        // A topic call that timed out is queued inside Firebase and still completes later.
        return done
    }

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
    }
}

internal suspend fun <T> Task<T>.await(): T? = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            task.isCanceled -> cont.cancel()
            error != null -> cont.resumeWithException(error)
            else -> cont.resume(task.result)
        }
    }
}
