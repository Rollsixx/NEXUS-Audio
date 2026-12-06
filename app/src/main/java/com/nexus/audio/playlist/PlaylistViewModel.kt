package com.nexus.audio.playlist

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.audio.library.LibraryTrack
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PlaylistViewModel(private val app: Application) : AndroidViewModel(app) {
    private val store = PlaylistStore(app)
    private val lock = Mutex()
    private val mutable = MutableStateFlow(PlaylistState())
    val state = mutable.asStateFlow()
    init { transact { null } }

    private fun transact(action: (List<Playlist>) -> String?) {
        viewModelScope.launch {
            lock.withLock {
                try {
                    val (playlists, message) = withContext(Dispatchers.IO) {
                        val message = action(store.read())
                        store.read() to message
                    }
                    mutable.value = PlaylistState(playlists, false, message)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { mutable.update { it.copy(loading = false, message = "Playlist operation failed. Check file access and try again.") } }
            }
        }
    }
    private fun stamp(p: Playlist) = p.copy(updatedAt = System.currentTimeMillis())
    private fun validName(value: String) = value.trim().take(100)
    fun clearMessage() { mutable.update { it.copy(message = null) } }
    fun create(name: String, uris: List<String> = emptyList()) = transact {
        val cleaned = validName(name)
        if (cleaned.isBlank()) "Enter a playlist name."
        else { store.write(stamp(Playlist(UUID.randomUUID().toString(), cleaned, appendUnique(emptyList(),uris)))); "Playlist created." }
    }
    fun rename(id: String, name: String) = transact { all ->
        val p = all.firstOrNull { it.id == id && id != FAVORITES_ID }
        val cleaned = validName(name)
        if (p == null || cleaned.isBlank()) "Unable to rename playlist."
        else { store.write(stamp(p.copy(name = cleaned))); "Playlist renamed." }
    }
    fun delete(id: String) = transact { if (id == FAVORITES_ID) "Favorites cannot be deleted." else { store.delete(id); "Playlist deleted." } }
    fun add(id: String, uris: List<String>) = transact { all ->
        val p = all.firstOrNull { it.id == id }
        if (p == null) "Playlist not found."
        else {
            val next = appendUnique(p.uris, uris)
            store.write(stamp(p.copy(uris = next)))
            "${next.size - p.uris.size} track(s) added."
        }
    }
    fun remove(id: String, uri: String) = transact { all ->
        all.firstOrNull { it.id == id }?.let { store.write(stamp(it.copy(uris = it.uris.filterNot { u -> u == uri }))) }
        null
    }
    fun move(id: String, uri: String, delta: Int) = transact { all ->
        all.firstOrNull { it.id == id }?.let { store.write(stamp(it.copy(uris = moveEntry(it.uris, uri, delta)))) }
        null
    }
    fun toggleFavorite(uri: String) = transact { all ->
        val p = all.firstOrNull { it.id == FAVORITES_ID } ?: Playlist(FAVORITES_ID,"Favorites")
        val added = uri !in p.uris
        store.write(stamp(p.copy(uris = if (added) appendUnique(p.uris,listOf(uri)) else p.uris.filterNot { it == uri })))
        if (added) "Added to Favorites." else "Removed from Favorites."
    }
    fun importPlaylist(uri: Uri, indexed: List<LibraryTrack>) = transact {
        val name = app.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null } ?: "Imported playlist"
        val bytes = requireNotNull(app.contentResolver.openInputStream(uri)).use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                total += n
                require(total <= 2 * 1024 * 1024) { "Playlist too large" }
                output.write(buffer,0,n)
            }
            output.toByteArray()
        }
        val matched = matchM3u(bytes.toString(Charsets.UTF_8).lineSequence().take(50000).toList(), indexed)
        if (matched.uris.isEmpty()) "No indexed tracks matched (${matched.unmatched} unmatched)."
        else {
            store.write(stamp(Playlist(UUID.randomUUID().toString(),validName(name.substringBeforeLast('.')).ifBlank { "Imported playlist" },matched.uris)))
            "Imported ${matched.uris.size}; ${matched.unmatched} unmatched; ${matched.duplicates} duplicates skipped."
        }
    }
    fun exportPlaylist(uri: Uri, playlist: Playlist, indexed: List<LibraryTrack>) = transact {
        val lookup = indexed.associateBy { it.uri }
        val available = playlist.uris.mapNotNull(lookup::get)
        requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use { out ->
            out.appendLine("#EXTM3U")
            available.forEach { t ->
                val label = (t.artist + " - " + t.title).replace('\n',' ').replace('\r',' ')
                val path = m3uPath(t)
                if (!path.contains('\n') && !path.contains('\r')) {
                    out.appendLine("#EXTINF:${t.durationMs / 1000},$label")
                    out.appendLine(path)
                }
            }
        }
        "Exported ${available.size} indexed track(s); ${playlist.uris.size - available.size} unavailable."
    }
}
