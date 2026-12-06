package com.nexus.audio.playback

import org.junit.Assert.*
import org.junit.Test

class NowPlayingLogicTest {
    @Test fun timerRemainingUsesElapsedTime() {
        assertEquals(30000L, remainingSleepMs(90000L, 60000L))
        assertEquals(0L, remainingSleepMs(90000L, 95000L))
        assertEquals(0L, remainingSleepMs(null, 95000L))
    }
    @Test fun movesEarlierTrackAfterCurrent() {
        assertEquals(2, playNextTarget(0, 2, 5))
    }
    @Test fun movesLaterTrackImmediatelyAfterCurrent() {
        assertEquals(2, playNextTarget(4, 1, 5))
    }
    @Test fun ignoresInvalidOrCurrentTrack() {
        assertNull(playNextTarget(1, 1, 3))
        assertNull(playNextTarget(-1, 1, 3))
        assertNull(playNextTarget(1, -1, 3))
        assertNull(playNextTarget(3, 1, 3))
    }
}
