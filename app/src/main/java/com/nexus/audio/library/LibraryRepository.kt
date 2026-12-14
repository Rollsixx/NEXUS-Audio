package com.nexus.audio.library

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class LibraryRepository(private val context: Context) {
    private val resolver = context.contentResolver
    private val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    suspend fun scan(previous: List<LibraryTrack>): List<LibraryTrack> {
        val old = previous.associateBy { it.uri }
        val columns = arrayOf("_id", "title", "artist", "album", "_display_name", "duration", "date_added", "date_modified",
            "_size", "mime_type", "year", "track", "album_id", "relative_path", "volume_name")
        val extended = columns + arrayOf("album_artist", "genre")
        val cursor = if (Build.VERSION.SDK_INT >= 30) {
            try { resolver.query(audio, extended, null, null, null) }
            catch (_: IllegalArgumentException) { resolver.query(audio, columns, null, null, null) }
        } else resolver.query(audio, columns, null, null, null)
        val jobContext=currentCoroutineContext()
        val rows = requireNotNull(cursor) { "MediaStore returned no cursor" }.use { c ->
            buildList {
                val indices=(extended).associateWith { c.getColumnIndex(it) }
                fun str(key: String): String {
                    val i = indices[key] ?: -1
                    return if (i < 0 || c.isNull(i)) "" else c.getString(i).orEmpty().trim().takeUnless { it.equals("<unknown>", true) }.orEmpty()
                }
                fun number(key: String): Long {
                    val i = c.getColumnIndex(key)
                    return if (i < 0 || c.isNull(i)) 0 else c.getLong(i)
                }
                while (c.moveToNext()) {
                    jobContext.ensureActive()
                    val volume = str("volume_name").ifBlank { MediaStore.VOLUME_EXTERNAL }
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), number("_id")).toString()
                    val name = str("_display_name").ifBlank { "Local audio" }
                    add(LibraryTrack(uri, str("title").ifBlank { name.substringBeforeLast('.') }, str("artist").ifBlank { "Unknown artist" },
                        str("album").ifBlank { "Unknown album" }, str("genre"), str("relative_path").trimEnd('/').ifBlank { "Unknown folder" },
                        name, number("duration").coerceAtLeast(0), number("date_added"), number("date_modified"), number("_size"), str("mime_type"),
                        number("year").toInt(), number("track").toInt(), str("album_artist"), number("album_id"), volume))
                }
            }
        }
        return rows.distinctBy { it.uri }.map { track ->
            currentCoroutineContext().ensureActive()
            val cached = old[track.uri]?.takeIf { it.modifiedSeconds == track.modifiedSeconds && it.sizeBytes == track.sizeBytes }
            if (cached != null) track.copy(genre = track.genre.ifBlank { cached.genre }, albumArtist = track.albumArtist.ifBlank { cached.albumArtist })
            else if (track.genre.isBlank() || track.albumArtist.isBlank()) enrich(track)
            else track
        }.map { it.copy(genre = it.genre.ifBlank { "Unknown genre" }) }
    }
    private fun enrich(track: LibraryTrack): LibraryTrack {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(track.uri))
            track.copy(
                genre = track.genre.ifBlank { retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty() },
                albumArtist = track.albumArtist.ifBlank { retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty() }
            )
        } catch (_: Exception) { track }
        finally { runCatching { retriever.release() } }
    }
}
