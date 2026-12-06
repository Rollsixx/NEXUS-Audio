package com.nexus.audio.playback

data class AudioTrack(val id: String, val title: String, val artist: String = "", val uri: String? = null, val modified: Long = 0L)
enum class RepeatSetting { OFF, ALL, ONE;
    fun next(): RepeatSetting = entries[(ordinal + 1) % entries.size]
}
data class PlaybackState(
    val queue: List<AudioTrack> = emptyList(),
    val index: Int = -1,
    val title: String = "",
    val artist: String = "",
    val currentUri: String? = null,
    val artworkVersion: Long = 0L,
    val playing: Boolean = false,
    val playRequested: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val seekable: Boolean = false,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatSetting = RepeatSetting.OFF,
    val error: String? = null,
    val connected: Boolean = false,
    val sleepRemainingMs: Long = 0L,
    val album: String = "",
    val details: AudioDetails = AudioDetails()
) {
    val hasTrack: Boolean get() = index in queue.indices
}
fun formatPlaybackTime(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000
    val hours = total / 3600
    val minutes = (total / 60) % 60
    val seconds = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}
