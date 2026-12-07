package com.codesphere.sdk.internal

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.R
import com.codesphere.sdk.push.PushConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** What a push shows: from `RemoteMessage.notification` plus its `data`. */
internal data class PushContent(
    val open: PushOpen,
    val title: String,
    val body: String?,
    val imageUrl: String?,
    val channelId: String?,
)

/**
 * Shows Codesphere pushes that arrive while the app is open (the system shows them itself when the
 * app is in the background), in the `general` channel, with the image when it loads in time.
 */
internal class NotificationPoster(
    context: Context,
    private val config: PushConfig,
    client: OkHttpClient,
    private val logger: CodesphereLogger,
) {
    private val app = context.applicationContext
    private val images = client.newBuilder().callTimeout(IMAGE_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()

    /** Creates the `general` channel unless the app made it already (then its settings stay). */
    fun ensureChannel() {
        val manager = NotificationManagerCompat.from(app)
        if (manager.getNotificationChannelCompat(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(app.getString(R.string.cs_channel_general))
                .build(),
        )
    }

    /** Runs on FCM's worker thread (it allows a few seconds): the image download blocks briefly. */
    fun show(content: PushContent): Boolean {
        if (!canPost()) return false
        val tap = Intent(app, PushOpenActivity::class.java).apply {
            putExtra(PushOpen.EXTRA_ID, content.open.notificationId.toString())
            putExtra(PushOpen.EXTRA_MESSAGE_ID, content.open.key)
            content.open.deepLink?.let { putExtra(PushOpen.EXTRA_LINK, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        val requestCode = content.open.notificationId.hashCode()
        val pending = PendingIntent.getActivity(
            app, requestCode, tap, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(app, content.channelId ?: CHANNEL_ID)
            .setSmallIcon(smallIcon())
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        color()?.let(builder::setColor)
        val image = content.imageUrl?.let(::loadImage)
        if (image != null) {
            builder.setLargeIcon(image)
            builder.setStyle(
                NotificationCompat.BigPictureStyle().bigPicture(image).bigLargeIcon(null as Bitmap?).setSummaryText(content.body),
            )
        } else if (!content.body.isNullOrEmpty()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
        }
        return try {
            NotificationManagerCompat.from(app).notify(TAG, requestCode, builder.build())
            true
        } catch (e: SecurityException) {
            logger.log(CodesphereLogger.Level.WARN, "notification not shown: permission missing", e)
            false
        } catch (e: RuntimeException) {
            // A bad icon or channel set by the app: skip this notification, never crash the app.
            logger.log(CodesphereLogger.Level.ERROR, "notification not shown", e)
            false
        }
    }

    private fun canPost(): Boolean {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * The app's icon choice, else the SDK's bell. Never the launcher icon (Android draws a coloured
     * icon as a white blob) and never 0 (Android refuses the notification).
     */
    private fun smallIcon(): Int {
        if (config.smallIcon != 0) return config.smallIcon
        val fromMeta = metaData()?.getInt(META_ICON, 0) ?: 0
        return if (fromMeta != 0) fromMeta else R.drawable.cs_ic_notification
    }

    private fun color(): Int? {
        config.color?.let { return it }
        val res = metaData()?.getInt(META_COLOR, 0) ?: 0
        return if (res != 0) runCatching { ContextCompat.getColor(app, res) }.getOrNull() else null
    }

    private fun metaData() = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            app.packageManager.getApplicationInfo(app.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        } else {
            @Suppress("DEPRECATION")
            app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
        }.metaData
    }.getOrNull()

    /** Downloads and scales the image; null when it is slow, too big or not an image. */
    private fun loadImage(url: String): Bitmap? = runCatching {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        images.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val length = response.body.contentLength()
            if (length > MAX_IMAGE_BYTES) return null
            val bytes = response.body.source().use { source ->
                source.request(MAX_IMAGE_BYTES + 1)
                if (source.buffer.size > MAX_IMAGE_BYTES) return null
                source.buffer.readByteArray()
            }
            decode(bytes)
        }
    }.onFailure { logger.log(CodesphereLogger.Level.INFO, "notification image not loaded", it) }.getOrNull()

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_IMAGE_SIDE || bounds.outHeight / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    internal companion object {
        const val CHANNEL_ID = "general"
        const val TAG = "codesphere"
        const val META_ICON = "com.google.firebase.messaging.default_notification_icon"
        const val META_COLOR = "com.google.firebase.messaging.default_notification_color"
        const val IMAGE_TIMEOUT_SECONDS = 6L
        const val MAX_IMAGE_BYTES = 4L * 1024 * 1024
        const val MAX_IMAGE_SIDE = 1024
    }
}
