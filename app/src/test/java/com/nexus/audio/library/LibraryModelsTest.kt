package com.nexus.audio.library

import org.junit.Assert.*
import org.junit.Test

class LibraryModelsTest {
    private fun track(uri: String, title: String, artist: String = "Artist", album: String = "Album", volume: String = "primary", albumId: Long = 1) =
        LibraryTrack(uri, title, artist, album, "Rock", "Music", "$title.mp3", 120000, 1, 2, 100, "audio/mpeg", 2024, 1, artist, albumId, volume)

    @Test fun searchMatchesMultipleFieldsIgnoringCase() {
        val a = track("a", "Sunrise", "Nova")
        assertEquals(listOf(a), visibleTracks(listOf(a, track("b", "Night")), "NOVA rise", emptySet(), false, LibrarySort.TITLE, false))
    }
    @Test fun deduplicationKeepsDifferentUris() {
        val a = track("a", "Same")
        val b = track("b", "Same")
        assertEquals(listOf(a, b), visibleTracks(listOf(a, a, b), "", emptySet(), false, LibrarySort.TITLE, false))
    }
    @Test fun hiddenTracksCanBeRestoredFromSeparateView() {
        val a = track("a", "Alpha")
        val b = track("b", "Beta")
        assertEquals(listOf(b), visibleTracks(listOf(a,b), "", setOf("a"), false, LibrarySort.TITLE, false))
        assertEquals(listOf(a), visibleTracks(listOf(a,b), "", setOf("a"), true, LibrarySort.TITLE, false))
    }
    @Test fun sortDescendingIsDeterministic() {
        val a = track("a", "Alpha")
        val b = track("b", "Beta")
        assertEquals(listOf(b,a), visibleTracks(listOf(a,b), "", emptySet(), false, LibrarySort.TITLE, true))
    }
    @Test fun sameAlbumIdsOnSeparateVolumesDoNotMerge() {
        val a = track("a", "One")
        val b = track("b", "Two", volume = "sdcard")
        assertEquals(2, groupTracks(listOf(a,b), LibraryCategory.ALBUMS).size)
        assertEquals(2, groupTracks(listOf(a,b), LibraryCategory.FOLDERS).size)
        assertEquals(1, groupTracks(listOf(a,b), LibraryCategory.ARTISTS).size)
    }
}
