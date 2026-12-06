package com.nexus.audio.playlist

import com.nexus.audio.library.LibraryTrack
import java.util.Locale

const val FAVORITES_ID = "favorites"
const val RECENT_ID = "recent"
data class Playlist(val id: String, val name: String, val uris: List<String> = emptyList(), val updatedAt: Long = 0)
data class PlaylistState(val playlists: List<Playlist> = emptyList(), val loading: Boolean = true, val message: String? = null) {
    val favorites: Set<String> get() = playlists.firstOrNull { it.id == FAVORITES_ID }?.uris?.toSet().orEmpty()
}
internal fun appendUnique(existing: List<String>, incoming: List<String>): List<String> =
    (existing + incoming).filter { it.isNotBlank() }.distinct()
internal fun moveEntry(entries: List<String>, uri: String, delta: Int): List<String> {
    val from = entries.indexOf(uri)
    if (from < 0) return entries
    val to = from + delta
    if (to !in entries.indices) return entries
    return entries.toMutableList().apply { add(to, removeAt(from)) }
}
fun recentTracks(tracks: List<LibraryTrack>, nowSeconds: Long): List<LibraryTrack> =
    tracks.filter { it.addedSeconds in (nowSeconds - 30L * 86400)..nowSeconds && it.addedSeconds > 0 }
        .sortedByDescending { it.addedSeconds }

internal data class PlaylistImport(val uris: List<String>, val unmatched: Int, val duplicates: Int)
internal fun matchM3u(lines: List<String>, tracks: List<LibraryTrack>): PlaylistImport {
    fun normalize(value: String) = value.trim().replace('\\', '/').removePrefix("./").trimStart('/').lowercase(Locale.ROOT)
    fun path(t: LibraryTrack): String = normalize(t.folder.trimEnd('/') + "/" + t.fileName)
    val byUri = tracks.associateBy { it.uri }
    val byPath = tracks.groupBy { path(it) }
    val byFullPath = tracks.groupBy { normalize(m3uPath(it)) }
    val byName = tracks.groupBy { normalize(it.fileName) }
    val result = linkedSetOf<String>()
    var unmatched = 0
    var duplicates = 0
    for (raw in lines) {
        val entry = raw.trim().removePrefix("\uFEFF")
        if (entry.isBlank() || entry.startsWith("#")) continue
        val found = byUri[entry] ?: run {
            if (entry.contains("://") && !entry.startsWith("file://", ignoreCase = true)) null
            else {
                val p = normalize(if (entry.startsWith("file://", true)) entry.substring(7) else entry)
                val full = byFullPath[p].orEmpty()
                val exact = byPath[p].orEmpty()
                val suffix = if (full.isNotEmpty()) full else if (exact.isNotEmpty()) exact else {
                    val segments = p.split('/')
                    (1 until segments.size - 1).flatMap { i -> byPath[segments.drop(i).joinToString("/")].orEmpty() }.distinctBy { it.uri }
                }
                if (suffix.size == 1) suffix.first()
                else if (suffix.isEmpty() && '/' !in p) byName[p].orEmpty().singleOrNull()
                else null
            }
        }
        if (found == null) unmatched++ else if (!result.add(found.uri)) duplicates++
    }
    return PlaylistImport(result.toList(), unmatched, duplicates)
}
internal fun m3uPath(t: LibraryTrack): String {
    val folder = t.folder.trim('/')
    if (folder.isBlank() || folder == "Unknown folder") return t.uri
    val relative = "$folder/" + t.fileName
    return when {
        t.volume == "external_primary" -> "/storage/emulated/0/$relative"
        t.volume.matches(Regex("[A-Za-z0-9-]+")) && t.volume != "external" && t.volume != "internal" -> "/storage/${t.volume}/$relative"
        else -> t.uri
    }
}
