package com.nexus.audio.library

import java.util.Locale

data class LibraryTrack(
    val uri: String, val title: String, val artist: String, val album: String,
    val genre: String, val folder: String, val fileName: String,
    val durationMs: Long, val addedSeconds: Long, val modifiedSeconds: Long,
    val sizeBytes: Long, val mimeType: String, val year: Int, val trackNumber: Int,
    val albumArtist: String = "", val albumId: Long = 0, val volume: String = ""
)
enum class LibraryCategory(val label: String) {
    SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists"), GENRES("Genres"), FOLDERS("Folders")
}
enum class LibrarySort(val label: String) {
    TITLE("Title"), ARTIST("Artist"), ALBUM("Album"), ADDED("Date added"), DURATION("Duration"), TRACK("Track number")
}
data class LibraryGroup(val key: String, val title: String, val subtitle: String, val tracks: List<LibraryTrack>)
data class LibraryState(
    val tracks: List<LibraryTrack> = emptyList(), val hidden: Set<String> = emptySet(),
    val authorized: Boolean = false, val loading: Boolean = false, val cached: Boolean = false,
    val error: String? = null
)
fun visibleTracks(tracks: List<LibraryTrack>, query: String, hidden: Set<String>, showHidden: Boolean,
                  sort: LibrarySort, descending: Boolean): List<LibraryTrack> {
    val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
    val filtered = tracks.distinctBy { it.uri }.filter { track ->
        (if (showHidden) track.uri in hidden else track.uri !in hidden) && (words.isEmpty() || run {
            val text = listOf(track.title, track.artist, track.album, track.albumArtist, track.genre, track.folder, track.fileName).joinToString(" ").lowercase(Locale.ROOT)
            words.all { it in text }
        })
    }
    val comparator = when (sort) {
        LibrarySort.TITLE -> compareBy<LibraryTrack> { it.title.lowercase(Locale.ROOT) }
        LibrarySort.ARTIST -> compareBy<LibraryTrack> { it.artist.lowercase(Locale.ROOT) }
        LibrarySort.ALBUM -> compareBy<LibraryTrack> { it.album.lowercase(Locale.ROOT) }
        LibrarySort.ADDED -> compareBy<LibraryTrack> { it.addedSeconds }
        LibrarySort.DURATION -> compareBy<LibraryTrack> { it.durationMs }
        LibrarySort.TRACK -> compareBy<LibraryTrack> { it.trackNumber }
    }.thenBy { it.title.lowercase(Locale.ROOT) }.thenBy { it.uri }
    return filtered.sortedWith(if (descending) comparator.reversed() else comparator)
}
fun groupTracks(tracks: List<LibraryTrack>, category: LibraryCategory): List<LibraryGroup> {
    if (category == LibraryCategory.SONGS) return emptyList()
    fun albumKey(t: LibraryTrack) = if (t.albumId > 0) t.volume + ":" + t.albumId else t.album + "\\u0000" + t.albumArtist.ifBlank { t.artist }
    return tracks.groupBy {
        when (category) {
            LibraryCategory.ALBUMS -> albumKey(it)
            LibraryCategory.ARTISTS -> it.artist
            LibraryCategory.GENRES -> it.genre
            LibraryCategory.FOLDERS -> it.volume + ":" + it.folder
            LibraryCategory.SONGS -> it.uri
        }
    }.map { (key, members) ->
        val first = members.first()
        val title = when (category) {
            LibraryCategory.ALBUMS -> first.album
            LibraryCategory.ARTISTS -> first.artist
            LibraryCategory.GENRES -> first.genre
            LibraryCategory.FOLDERS -> first.folder
            LibraryCategory.SONGS -> first.title
        }
        LibraryGroup(key, title, when (category) {
            LibraryCategory.ALBUMS -> first.albumArtist.ifBlank { first.artist }
            LibraryCategory.FOLDERS -> first.volume
            else -> ""
        }, members)
    }.sortedWith(compareBy<LibraryGroup> { it.title.lowercase(Locale.ROOT) }.thenBy { it.key })
}
