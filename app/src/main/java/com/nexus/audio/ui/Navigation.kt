package com.nexus.audio.ui

enum class Destination(val label: String, val glyph: String) {
    HOME("Home", "⌂"),
    LIBRARY("Library", "♫"),
    LAB("Audio Lab", "≋"),
    SETTINGS("Settings", "⚙"),
    PLAYER("Now Playing", "▶")
}
val mainDestinations = listOf(Destination.HOME, Destination.LIBRARY, Destination.LAB, Destination.SETTINGS)
data class NavigationState(val tab: Destination = Destination.HOME, val playerOpen: Boolean = false) {
    val current: Destination get() = if (playerOpen) Destination.PLAYER else tab
    fun select(destination: Destination): NavigationState =
        if (destination == Destination.PLAYER) copy(playerOpen = true)
        else NavigationState(tab = destination)
    fun back(): NavigationState = if (playerOpen) copy(playerOpen = false) else NavigationState()
}
enum class LibraryFilter(val label: String) {
    SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists"), FOLDERS("Folders"), PLAYLISTS("Playlists")
}
