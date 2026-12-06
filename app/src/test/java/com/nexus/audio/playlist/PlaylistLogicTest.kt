package com.nexus.audio.playlist

import com.nexus.audio.library.LibraryTrack
import org.junit.Assert.*
import org.junit.Test

class PlaylistLogicTest {
    private fun track(uri: String, file: String = "Song.mp3", folder: String = "Music", volume: String = "external_primary", added: Long = 1) =
        LibraryTrack(uri, file, "Artist", "Album", "Rock", folder, file, 1000, added, 2, 100, "audio/mpeg", 2024, 1, volume = volume)
    @Test fun deduplicatesInOriginalOrder() {
        assertEquals(listOf("a","b","c"), appendUnique(listOf("a","b"),listOf("b","c","a","")))
    }
    @Test fun movesOnlyValidEntries() {
        assertEquals(listOf("b","a","c"), moveEntry(listOf("a","b","c"),"a",1))
        assertEquals(listOf("a","b"), moveEntry(listOf("a","b"),"a",-1))
        assertEquals(listOf("a","b"), moveEntry(listOf("a","b"),"missing",1))
    }
    @Test fun importsLocalPathsAndDeduplicates() {
        val t = track("content://media/a")
        val result = matchM3u(listOf("#EXTM3U","#EXTINF:1,Song",m3uPath(t),t.uri,"https://example.com/audio.mp3"), listOf(t))
        assertEquals(listOf(t.uri),result.uris)
        assertEquals(1,result.duplicates)
        assertEquals(1,result.unmatched)
    }
    @Test fun rejectsAmbiguousNamesAndResolvesKnownVolumes() {
        val a = track("a")
        val b = track("b",volume = "abcd-1234")
        assertEquals(1,matchM3u(listOf("Song.mp3"),listOf(a,b)).unmatched)
        assertEquals(listOf(b.uri),matchM3u(listOf(m3uPath(b)),listOf(a,b)).uris)
    }
    @Test fun recentlyAddedUsesThirtyDayWindow() {
        val now = 100L * 86400
        assertEquals(listOf("new","old"), recentTracks(listOf(track("expired",added = now - 31L * 86400),track("old",added = now - 29L * 86400),track("new",added = now)),now).map { it.uri })
    }
}
