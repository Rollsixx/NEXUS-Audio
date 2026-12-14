package com.nexus.audio.playback

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AudioDetails(val mime: String? = null, val sampleRate: Int? = null, val channels: Int? = null, val bitrate: Int? = null, val bitDepth: Int? = null)

internal suspend fun readAudioDetails(context: Context, source: String): AudioDetails = withContext(Dispatchers.IO) {
    val uri = Uri.parse(source)
    val extractor = MediaExtractor()
    val retriever = MediaMetadataRetriever()
    try {
        val format = runCatching {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        }.getOrNull()
        fun positive(key: String): Int? = runCatching { format?.getInteger(key) }.getOrNull()?.takeIf { it > 0 }
        val metadata = runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.takeIf { it > 0 }
        }.getOrNull()
        AudioDetails(format?.getString(MediaFormat.KEY_MIME), positive(MediaFormat.KEY_SAMPLE_RATE),
            positive(MediaFormat.KEY_CHANNEL_COUNT), positive(MediaFormat.KEY_BIT_RATE) ?: metadata,
            positive("bits-per-sample")?.takeIf { it in 8..64 })
    } finally {
        runCatching { extractor.release() }
        runCatching { retriever.release() }
    }
}
