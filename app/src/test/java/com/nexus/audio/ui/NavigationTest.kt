package com.nexus.audio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    @Test fun playerBackRestoresSelectedTab() {
        val library = NavigationState().select(Destination.LIBRARY)
        val player = library.select(Destination.PLAYER)
        assertEquals(Destination.PLAYER, player.current)
        assertEquals(library, player.back())
    }
    @Test fun mainTabSelectionClosesPlayer() {
        val state = NavigationState().select(Destination.PLAYER).select(Destination.LAB)
        assertEquals(Destination.LAB, state.current)
        assertFalse(state.playerOpen)
    }
    @Test fun backFromSecondaryTabReturnsHome() {
        assertEquals(Destination.HOME, NavigationState().select(Destination.SETTINGS).back().current)
    }
    @Test fun playerIsNotABottomNavigationTab() {
        assertTrue(mainDestinations.contains(Destination.HOME))
        assertFalse(mainDestinations.contains(Destination.PLAYER))
        assertEquals(4, mainDestinations.size)
    }
}
