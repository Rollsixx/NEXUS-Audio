package com.nexus.audio.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.ui.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private object ArtworkLoader {
    private val slots = Semaphore(2)
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val missing = LruCache<String, Boolean>(2000)
    suspend fun load(context: Context, uri: String, modified: Long): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri:$modified"
        cache.get(key)?.let { return@withContext it }
        if (missing.get(key) == true) return@withContext null
        slots.withPermit {
            cache.get(key)?.let { return@withPermit it }
            if (missing.get(key) == true) return@withPermit null
            val retriever = MediaMetadataRetriever()
            val bitmap = try {
                retriever.setDataSource(context, Uri.parse(uri))
                retriever.embeddedPicture?.let { bytes ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 768) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            } catch (_: Exception) { null }
            finally { runCatching { retriever.release() } }
            if (bitmap != null) cache.put(key, bitmap) else missing.put(key, true)
            bitmap
        }
    }
}

@Composable fun LibraryArtwork(uri: String?, modifier: Modifier = Modifier, modified: Long = 0L) {
    val context = LocalContext.current.applicationContext
    var bitmap by remember(uri, modified) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, modified) {
        bitmap = uri?.takeIf { it.isNotBlank() }?.let { ArtworkLoader.load(context, it, modified) }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        val loaded = bitmap
        if (loaded == null) Artwork(Modifier.matchParentSize())
        else Image(loaded.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

@Composable fun rememberArtworkAccent(uri: String?, modified: Long): androidx.compose.ui.graphics.Color {
    val context = LocalContext.current.applicationContext
    var accent by remember(uri, modified) { mutableStateOf(com.nexus.audio.ui.Violet) }
    LaunchedEffect(uri, modified) {
        val source = uri ?: return@LaunchedEffect
        val bitmap = ArtworkLoader.load(context, source, modified) ?: return@LaunchedEffect
        accent = withContext(Dispatchers.Default) {
            val hsv = FloatArray(3)
            val bins = FloatArray(24)
            for (y in 0 until 12) for (x in 0 until 12) {
                val pixel = bitmap.getPixel(x * (bitmap.width - 1) / 11, y * (bitmap.height - 1) / 11)
                if (android.graphics.Color.alpha(pixel) < 128) continue
                android.graphics.Color.colorToHSV(pixel, hsv)
                if (hsv[1] > .22f && hsv[2] > .18f) {
                    val bucket = (hsv[0] / 15f).toInt().coerceIn(0, 23)
                    bins[bucket] += hsv[1] * hsv[2]
                }
            }
            val best = bins.indices.maxByOrNull { bins[it] } ?: 0
            if (bins[best] <= 0) com.nexus.audio.ui.Violet
            else androidx.compose.ui.graphics.Color(android.graphics.Color.HSVToColor(floatArrayOf(best * 15f + 7.5f, .48f, 1f)))
        }
    }
    return accent
}
