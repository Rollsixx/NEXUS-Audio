package com.nexus.audio.playback

import org.junit.Assert.*
import org.junit.Test

class SessionSnapshotTest {
    private val tracks = listOf("a", "b", "c").map { SavedTrack(it, "content://media/$it", it, "", "") }
    @Test fun preservesPositionWhenCurrentTrackSurvives() {
        val restored = SavedSession(tracks, 1, 42000, true, 2).retaining { it.id != "a" }
        assertEquals(listOf("b", "c"), restored.tracks.map { it.id })
        assertEquals(0, restored.index)
        assertEquals(42000L, restored.positionMs)
        assertTrue(restored.shuffle)
        assertEquals(2, restored.repeat)
    }
    @Test fun advancesToNextAvailableWhenCurrentTrackIsMissing() {
        val restored = SavedSession(tracks, 1, 42000, false, 0).retaining { it.id != "b" }
        assertEquals("c", restored.tracks[restored.index].id)
        assertEquals(0L, restored.positionMs)
    }
    @Test fun fallsBackToPreviousTrackWhenLastIsMissing() {
        val restored = SavedSession(tracks, 2, 42000, false, 0).retaining { it.id != "c" }
        assertEquals("b", restored.tracks[restored.index].id)
        assertEquals(0L, restored.positionMs)
    }
    @Test fun handlesNoAccessibleTracks() {
        val restored = SavedSession(tracks, 1, 42000, false, 0).retaining { false }
        assertTrue(restored.tracks.isEmpty())
        assertEquals(0, restored.index)
        assertEquals(0L, restored.positionMs)
    }
}
