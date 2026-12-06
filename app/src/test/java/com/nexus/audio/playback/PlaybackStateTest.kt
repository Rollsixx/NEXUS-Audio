package com.nexus.audio.playback

import org.junit.Assert.*
import org.junit.Test

class PlaybackStateTest {
    @Test fun formatsDurations() {
        assertEquals("0:00", formatPlaybackTime(-1))
        assertEquals("1:05", formatPlaybackTime(65000))
        assertEquals("1:01:01", formatPlaybackTime(3661000))
    }
    @Test fun emptyQueueHasNoTrack() {
        assertFalse(PlaybackState().hasTrack)
        assertFalse(PlaybackState(queue = listOf(AudioTrack("1", "Song")), index = 1).hasTrack)
        assertTrue(PlaybackState(queue = listOf(AudioTrack("1", "Song")), index = 0).hasTrack)
    }
    @Test fun repeatCycles() {
        assertEquals(RepeatSetting.ALL, RepeatSetting.OFF.next())
        assertEquals(RepeatSetting.ONE, RepeatSetting.ALL.next())
        assertEquals(RepeatSetting.OFF, RepeatSetting.ONE.next())
    }
}
