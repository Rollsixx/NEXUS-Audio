package com.nexus.audio.playback

data class SavedTrack(val id: String, val uri: String, val title: String, val artist: String, val album: String, val modified: Long = 0)
data class SavedSession(val tracks: List<SavedTrack>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int) {
    fun retaining(allowed: (SavedTrack) -> Boolean): SavedSession {
        val kept = tracks.withIndex().filter { allowed(it.value) }
        if (kept.isEmpty()) return copy(tracks = emptyList(), index = 0, positionMs = 0)
        val same = kept.indexOfFirst { it.index == index }
        val next = kept.indexOfFirst { it.index > index }
        return copy(tracks = kept.map { it.value }, index = if (same >= 0) same else if (next >= 0) next else kept.lastIndex,
            positionMs = if (same >= 0) positionMs.coerceAtLeast(0) else 0)
    }
}
