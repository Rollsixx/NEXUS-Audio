package com.nexus.audio.playback

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.nexus.audio.library.LibraryTrack

@OptIn(UnstableApi::class)
class PlaybackViewModel(application: Application) : AndroidViewModel(application) {
    private val player = ExoPlayer.Builder(application).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        setHandleAudioBecomingNoisy(true)
    }
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    private val handler = Handler(Looper.getMainLooper())
    private var error: String? = null
    private var importJob: Job? = null
    private var foreground = false
    private val ticker = object : Runnable {
        override fun run() {
            publish()
            handler.postDelayed(this, 350L)
        }
    }
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { publish() }
        override fun onPlayerError(failure: PlaybackException) {
            error = "Unable to play this file (" + failure.errorCodeName + "). Try another track or retry."
            publish()
        }
    }
    init { player.addListener(listener); handler.post(ticker) }

    fun setForeground(value: Boolean) {
        foreground = value
        if (!value) player.pause()
        publish()
    }

    fun importTracks(uris: List<Uri>, append: Boolean = false) {
        val selected = uris.filter { it.scheme == "content" }
        if (selected.isEmpty()) return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                selected.distinct().map { uri ->
                    val name = runCatching {
                        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Local audio"
                    MediaItem.Builder().setUri(uri).setMediaId(UUID.randomUUID().toString())
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(name).build()).build()
                }
            }
            error = null
            if (append && player.mediaItemCount > 0) {
                player.addMediaItems(items)
            } else {
                player.setMediaItems(items)
                player.prepare()
                if (foreground) player.play()
            }
            publish()
        }
    }
    private val artworkVersions = mutableMapOf<String, Long>()
    fun playLibrary(tracks: List<LibraryTrack>, startUri: String? = null, append: Boolean = false) {
        if (tracks.isEmpty()) return
        importJob?.cancel()
        error = null
        if (!append || player.mediaItemCount == 0) artworkVersions.clear()
        tracks.forEach { artworkVersions[it.uri] = it.modifiedSeconds }
        val items = tracks.distinctBy { it.uri }.map { track ->
            MediaItem.Builder().setUri(Uri.parse(track.uri)).setMediaId(UUID.randomUUID().toString())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                    .setAlbumTitle(track.album).build()).build()
        }
        if (append && player.mediaItemCount > 0) player.addMediaItems(items)
        else {
            val start = tracks.distinctBy { it.uri }.indexOfFirst { it.uri == startUri }.coerceAtLeast(0)
            player.setMediaItems(items, start, 0L)
            player.prepare()
            if (foreground) player.play()
        }
        publish()
    }
    fun togglePlay() {
        if (player.mediaItemCount == 0) return
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause()
        else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) { error = null; player.prepare() }
            if (foreground) player.play()
        }
        publish()
    }
    fun seek(position: Long) {
        if (player.isCurrentMediaItemSeekable && player.duration > 0) player.seekTo(position.coerceIn(0L, player.duration))
        publish()
    }
    fun previous() { if (player.mediaItemCount > 0) { error = null; player.seekToPrevious() }; publish() }
    fun next() { if (player.hasNextMediaItem()) { error = null; player.seekToNextMediaItem() }; publish() }
    fun select(index: Int) {
        if (index !in 0 until player.mediaItemCount) return
        error = null
        player.seekToDefaultPosition(index)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (foreground) player.play()
        publish()
    }
    fun remove(index: Int) {
        if (index !in 0 until player.mediaItemCount) return
        player.removeMediaItem(index)
        if (player.mediaItemCount == 0) { player.pause(); error = null }
        publish()
    }
    fun move(index: Int, target: Int) {
        if (index in 0 until player.mediaItemCount && target in 0 until player.mediaItemCount) player.moveMediaItem(index, target)
        publish()
    }
    fun clear() { importJob?.cancel(); player.pause(); player.clearMediaItems(); error = null; publish() }
    fun toggleShuffle() { player.shuffleModeEnabled = !player.shuffleModeEnabled; publish() }
    fun cycleRepeat() {
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        publish()
    }
    fun retry() {
        if (player.mediaItemCount == 0) return
        error = null; player.prepare(); if (foreground) player.play(); publish()
    }
    private fun publish() {
        val queue = (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            AudioTrack(item.mediaId, item.mediaMetadata.title?.toString() ?: "Local audio")
        }
        val index = if (queue.isEmpty()) -1 else player.currentMediaItemIndex
        val metadata = player.mediaMetadata
        val duration = player.duration.takeIf { it > 0 } ?: 0L
        mutableState.value = PlaybackState(
            queue = queue, index = index,
            title = if (index in queue.indices) metadata.title?.toString() ?: queue[index].title else "",
            artist = if (index in queue.indices) metadata.artist?.toString().orEmpty() else "",
            currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString(),
            artworkVersion = player.currentMediaItem?.localConfiguration?.uri?.toString()?.let { artworkVersions[it] } ?: 0L,
            playing = player.isPlaying, playRequested = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            buffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = if (queue.isEmpty()) 0L else player.currentPosition.coerceAtLeast(0L),
            durationMs = duration, seekable = duration > 0 && player.isCurrentMediaItemSeekable,
            canNext = player.hasNextMediaItem(), canPrevious = queue.isNotEmpty(),
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatSetting.ALL
                Player.REPEAT_MODE_ONE -> RepeatSetting.ONE
                else -> RepeatSetting.OFF
            }, error = error
        )
    }
    override fun onCleared() {
        importJob?.cancel()
        handler.removeCallbacks(ticker)
        player.removeListener(listener)
        player.release()
        super.onCleared()
    }
}
