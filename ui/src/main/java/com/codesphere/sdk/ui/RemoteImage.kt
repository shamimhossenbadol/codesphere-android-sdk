package com.codesphere.sdk.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Small image loader for the console's images (promotion art, app icons, notification pictures):
 * HTTP disk cache, memory cache, downsampled to the size drawn. No extra library.
 */
internal object ImageLoader {
    private const val MAX_BYTES = 6L * 1024 * 1024

    @Volatile private var client: OkHttpClient? = null
    private val memory = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(url: String, sizePx: Int): ImageBitmap? = memory.get(key(url, sizePx))

    suspend fun load(context: Context, url: String, sizePx: Int): ImageBitmap? {
        cached(url, sizePx)?.let { return it }
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                http(context).newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful || response.body.contentLength() > MAX_BYTES) return@use null
                    val source = response.body.source()
                    source.request(MAX_BYTES + 1)
                    if (source.buffer.size > MAX_BYTES) return@use null
                    decode(source.buffer.readByteArray(), sizePx)
                }
            }.getOrNull()?.also { memory.put(key(url, sizePx), it) }
        }
    }

    private fun decode(bytes: ByteArray, sizePx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val target = sizePx.coerceAtLeast(1)
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    private fun http(context: Context): OkHttpClient = client ?: synchronized(this) {
        client ?: OkHttpClient.Builder()
            .cache(Cache(File(context.applicationContext.cacheDir, "codesphere_images"), 24L * 1024 * 1024))
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
            .also { client = it }
    }

    private fun key(url: String, sizePx: Int) = "$sizePx|$url"
}

/**
 * An image from a URL that fades in when it arrives; a soft placeholder until then (and when it fails).
 * [size] is the largest side it is drawn at, used to decode no bigger than needed.
 */
@Composable
internal fun RemoteImage(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val cached = remember(url, px) { url?.let { ImageLoader.cached(it, px) } }
    var image by remember(url, px) { mutableStateOf(cached) }
    val alpha = remember(url, px) { Animatable(if (cached != null) 1f else 0f) }
    LaunchedEffect(url, px) {
        if (image == null && url != null) {
            image = ImageLoader.load(context, url, px)
            if (image != null) alpha.animateTo(1f, CodesphereMotion.fadeIn(280))
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize().graphicsLayer { this.alpha = alpha.value },
            )
        }
    }
}
