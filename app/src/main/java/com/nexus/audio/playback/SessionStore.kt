package com.nexus.audio.playback

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.nexus.audio.library.audioPermission
import org.json.JSONArray
import org.json.JSONObject

internal const val SOURCE_URI = "nexus.source_uri"
internal const val ARTWORK_VERSION = "nexus.artwork_version"

@OptIn(UnstableApi::class)
internal fun SavedTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id).setUri(Uri.parse(uri))
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(uri)).build())
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setExtras(Bundle().apply { putString(SOURCE_URI, uri); putLong(ARTWORK_VERSION, modified) }).build())
    .build()

@OptIn(UnstableApi::class)
internal fun MediaItem.sourceUri(): String? = localConfiguration?.uri?.toString()
    ?: requestMetadata.mediaUri?.toString() ?: mediaMetadata.extras?.getString(SOURCE_URI)

@OptIn(UnstableApi::class)
internal class SessionStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("nexus_playback_session", Context.MODE_PRIVATE)
    private var previousQueue: String? = null
    fun save(player: Player) {
        val items = (0 until player.mediaItemCount).mapNotNull { index ->
            val item = player.getMediaItemAt(index)
            val uri = item.sourceUri()?.takeIf { Uri.parse(it).scheme == "content" } ?: return@mapNotNull null
            SavedTrack(item.mediaId, uri, item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString().orEmpty(), item.mediaMetadata.albumTitle?.toString().orEmpty(),
                item.mediaMetadata.extras?.getLong(ARTWORK_VERSION) ?: 0L)
        }
        val queue = JSONArray().apply {
            items.forEach { t -> put(JSONObject().apply {
                put("id", t.id); put("uri", t.uri); put("title", t.title); put("artist", t.artist)
                put("album", t.album); put("modified", t.modified)
            }) }
        }.toString()
        val index = items.indexOfFirst { it.id == player.currentMediaItem?.mediaId }.coerceAtLeast(0)
        val editor = prefs.edit().putInt("index", index)
            .putLong("position", if (items.isEmpty()) 0L else player.currentPosition.coerceAtLeast(0))
            .putBoolean("shuffle", player.shuffleModeEnabled).putInt("repeat", player.repeatMode)
        if (queue != previousQueue) { editor.putString("queue", queue); previousQueue = queue }
        editor.apply()
    }
    fun load(): SavedSession? = runCatching {
        val array = JSONArray(prefs.getString("queue", "[]") ?: "[]")
        val tracks = buildList {
            for (i in 0 until array.length()) {
                val t = array.getJSONObject(i)
                add(SavedTrack(t.getString("id"), t.getString("uri"), t.optString("title"), t.optString("artist"), t.optString("album"), t.optLong("modified")))
            }
        }
        val repeat = prefs.getInt("repeat", Player.REPEAT_MODE_OFF).takeIf { it in 0..2 } ?: Player.REPEAT_MODE_OFF
        val saved = SavedSession(tracks, prefs.getInt("index", 0).coerceIn(0, tracks.lastIndex.coerceAtLeast(0)),
            prefs.getLong("position", 0).coerceAtLeast(0), prefs.getBoolean("shuffle", false), repeat)
        val grants = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        val mediaAllowed = context.checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED
        saved.retaining { track ->
            val uri = Uri.parse(track.uri)
            uri.scheme == "content" && (track.uri in grants || (uri.authority == "media" && mediaAllowed))
        }
    }.getOrNull()
}
