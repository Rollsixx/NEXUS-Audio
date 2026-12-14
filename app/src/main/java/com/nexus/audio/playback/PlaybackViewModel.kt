package com.nexus.audio.playback

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.PlaybackParameters
import com.nexus.audio.dsp.AudiophileRuntime
import com.nexus.audio.studio.StudioRuntime
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.nexus.audio.library.LibraryTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(UnstableApi::class)
class PlaybackViewModel(private val app: Application) : AndroidViewModel(app) {
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var connection: ListenableFuture<MediaController>? = null
    private var foreground = false
    private var closed = false
    private var importJob: Job? = null
    private var error: String? = null
    private var detailsSource: Pair<String?, Long>? = null
    private var details = AudioDetails()
    private var detailsJob: Job? = null
    private var queueTimeline:Timeline?=null
    private var queueOwner:MediaController?=null
    private var cachedQueue:List<AudioTrack> = emptyList()
    fun startSleepTimer(minutes: Int) {
        if (controller != null) { SleepTimer.start(minutes); publish() }
    }
    fun cancelSleepTimer() { SleepTimer.cancel(); publish() }
    fun playNext(id: String) = withPlayer { p ->
        val index = (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return@withPlayer
        if (p.shuffleModeEnabled || p.repeatMode == Player.REPEAT_MODE_ONE) return@withPlayer
        val target = playNextTarget(index, p.currentMediaItemIndex, p.mediaItemCount) ?: return@withPlayer
        if (target != index) p.moveMediaItem(index, target)
    }
    fun selectTrack(id: String) = withPlayer { p ->
        val index = (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return@withPlayer
        p.seekToDefaultPosition(index)
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        error = null
        p.play()
    }
    fun removeTrack(id: String) = withPlayer { p ->
        val index = (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return@withPlayer
        p.removeMediaItem(index)
        if (p.mediaItemCount == 0) { p.pause(); error = null; SleepTimer.cancel() }
    }
    fun moveTrack(id: String, delta: Int) = withPlayer { p ->
        val index = (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return@withPlayer
        val target = index + delta
        if (target in 0 until p.mediaItemCount) p.moveMediaItem(index, target)
    }
    private var pending: ((MediaController) -> Unit)? = null
    private val ticker = object : Runnable {
        override fun run() {
            if(controller?.isPlaying==true || controller?.playWhenReady==true || SleepTimer.state.value!=null || mutableState.value.sleepRemainingMs>0)publish()
            if (foreground) handler.postDelayed(this, 350)
        }
    }
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if(events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_MEDIA_METADATA_CHANGED))queueTimeline=null
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_READY)) {
                if (player.playerError == null) error = null
            }
            publish()
        }
        override fun onPlayerError(failure: PlaybackException) {
            error = "Unable to play this file (" + failure.errorCodeName + "). Try another track or retry."
            publish()
        }
    }
    fun setForeground(value: Boolean) {
        foreground = value
        handler.removeCallbacks(ticker)
        if (value) { connect(); handler.post(ticker) }
        // Activity visibility never pauses or releases the service-owned player.
    }
    private fun connect() {
        if (closed || controller != null || connection != null) return
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).setListener(object : MediaController.Listener {
            override fun onDisconnected(disconnected: MediaController) {
                if (controller !== disconnected || closed) return
                disconnected.removeListener(playerListener)
                controller = null
                connection?.let { MediaController.releaseFuture(it) }
                connection = null
                error = "Playback service disconnected. Reconnecting when possible."
                publish()
                if (foreground) handler.postDelayed({ connect() }, 1000)
            }
        }).buildAsync()
        connection = future
        future.addListener({
            if (closed || connection !== future) return@addListener
            try {
                val ready = future.get()
                controller = ready
                ready.addListener(playerListener)
                error = null
                val action = pending
                pending = null
                if (action != null) action(ready)
                publish()
            } catch (e: Exception) {
                controller?.removeListener(playerListener)
                controller = null
                connection = null
                MediaController.releaseFuture(future)
                pending = null
                error = "Could not connect to playback service. Tap retry."
                publish()
            }
        }, app.mainExecutor)
    }
    private fun withPlayer(action: (MediaController) -> Unit) {
        val ready = controller
        if (ready != null) { action(ready); publish() }
        else {
            pending = action
            connect()
            publish()
        }
    }

    fun importTracks(uris: List<Uri>, append: Boolean = false) {
        val selected = uris.filter { it.scheme == "content" }.distinct()
        if (selected.isEmpty()) return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                selected.map { uri ->
                    // OpenDocument grants persist only where the provider supports them.
                    runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    val name = runCatching {
                        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Local audio"
                    SavedTrack(UUID.randomUUID().toString(), uri.toString(), name, "", "").toMediaItem()
                }
            }
            load(items, 0, append)
        }
    }
    fun playLibrary(tracks: List<LibraryTrack>, startUri: String? = null, append: Boolean = false) {
        val unique = tracks.distinctBy { it.uri }
        if (unique.isEmpty()) return
        importJob?.cancel()
        val items = unique.map { t ->
            SavedTrack(UUID.randomUUID().toString(), t.uri, t.title, t.artist, t.album, t.modifiedSeconds).toMediaItem()
        }
        load(items, unique.indexOfFirst { it.uri == startUri }.coerceAtLeast(0), append)
    }
    fun playPlaylist(tracks: List<LibraryTrack>, shuffle: Boolean) {
        val unique = tracks.distinctBy { it.uri }
        if (unique.isEmpty()) return
        importJob?.cancel()
        val items = unique.map { t -> SavedTrack(UUID.randomUUID().toString(), t.uri, t.title, t.artist, t.album, t.modifiedSeconds).toMediaItem() }
        withPlayer { p ->
            error = null
            p.shuffleModeEnabled = shuffle
            p.setMediaItems(items, if (shuffle) items.indices.random() else 0, 0L)
            p.prepare()
            p.play()
        }
    }
    fun canInsertNext(): Boolean = state.value.let { it.connected && !it.shuffle && it.repeat != RepeatSetting.ONE }
    fun insertNext(t: LibraryTrack) {
        val item = SavedTrack(UUID.randomUUID().toString(), t.uri, t.title, t.artist, t.album, t.modifiedSeconds).toMediaItem()
        withPlayer { p ->
            if (!p.shuffleModeEnabled && p.repeatMode != Player.REPEAT_MODE_ONE) {
                if (p.mediaItemCount == 0) {
                    p.setMediaItem(item)
                    p.prepare()
                    p.play()
                } else p.addMediaItem((p.currentMediaItemIndex + 1).coerceIn(0, p.mediaItemCount), item)
            }
        }
    }
    private fun load(items: List<MediaItem>, start: Int, append: Boolean) = withPlayer { player ->
        error = null
        if (append && player.mediaItemCount > 0) player.addMediaItems(items)
        else {
            player.setMediaItems(items, start, 0L)
            player.prepare()
            player.play()
        }
    }
    fun togglePlay() = withPlayer { p ->
        if (p.mediaItemCount > 0) {
            if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) p.pause()
            else {
                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
                if (p.playbackState == Player.STATE_IDLE) { error = null; p.prepare() }
                p.play()
            }
        }
    }
    fun studioParameters(speed:Float,pitch:Float)=withPlayer { p ->
        if(speed==1f && pitch==1f || (!AudiophileRuntime.settings.value.unprocessed && AudiophileRuntime.path.value.outputEncoding=="16-bit PCM")){
            p.playbackParameters=PlaybackParameters(speed.coerceIn(.5f,2f),pitch.coerceIn(.5f,2f))
        }
    }
    fun compareAt(uri:String,position:Long,maxPosition:Long)=withPlayer { p ->
        val i=(0 until p.mediaItemCount).firstOrNull{p.getMediaItemAt(it).sourceUri()==uri} ?: return@withPlayer
        StudioRuntime.setLoop(null)
        p.seekTo(i,position.coerceIn(0L,maxPosition.coerceAtLeast(0)))
        if(p.playbackState==Player.STATE_IDLE)p.prepare()
        p.play()
    }
    fun seek(position: Long) = withPlayer { p ->
        if (p.isCurrentMediaItemSeekable && p.duration > 0) p.seekTo(position.coerceIn(0L, p.duration))
    }
    fun previous() = withPlayer { p -> if (p.mediaItemCount > 0) { error = null; p.seekToPrevious() } }
    fun next() = withPlayer { p -> if (p.hasNextMediaItem()) { error = null; p.seekToNextMediaItem() } }
    fun select(index: Int) = withPlayer { p ->
        if (index in 0 until p.mediaItemCount) {
            error = null; p.seekToDefaultPosition(index)
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }
    fun remove(index: Int) = withPlayer { p ->
        if (index in 0 until p.mediaItemCount) {
            p.removeMediaItem(index)
            if (p.mediaItemCount == 0) { p.pause(); error = null }
        }
    }
    fun move(index: Int, target: Int) = withPlayer { p ->
        if (index in 0 until p.mediaItemCount && target in 0 until p.mediaItemCount) p.moveMediaItem(index, target)
    }
    fun clear() { importJob?.cancel(); withPlayer { p -> p.pause(); p.clearMediaItems(); error = null; SleepTimer.cancel() } }
    fun toggleShuffle() = withPlayer { p -> p.shuffleModeEnabled = !p.shuffleModeEnabled }
    fun cycleRepeat() = withPlayer { p ->
        p.repeatMode = when (p.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun retry() {
        if (controller == null) { error = null; connect(); publish(); return }
        withPlayer { p -> if (p.mediaItemCount > 0) { error = null; p.prepare(); p.play() } }
    }
    private fun publish() {
        val p = controller
        if (p == null) {
            queueOwner=null;queueTimeline=null;cachedQueue=emptyList()
            mutableState.value = PlaybackState(error = error, connected = false)
            return
        }
        val timeline=p.currentTimeline
        if(queueOwner!==p || queueTimeline!==timeline || cachedQueue.size!=p.mediaItemCount){
            queueOwner=p;queueTimeline=timeline
            cachedQueue = (0 until p.mediaItemCount).map { i ->
            val item = p.getMediaItemAt(i)
            AudioTrack(item.mediaId, item.mediaMetadata.title?.toString() ?: "Local audio", item.mediaMetadata.artist?.toString().orEmpty(), item.sourceUri(), item.mediaMetadata.extras?.getLong(ARTWORK_VERSION) ?: 0L)
            }
        }
        val queue=cachedQueue
        val index = if (queue.isEmpty()) -1 else p.currentMediaItemIndex
        val metadata = p.mediaMetadata
        val current = p.currentMediaItem
        val sourceKey = current?.sourceUri() to (current?.mediaMetadata?.extras?.getLong(ARTWORK_VERSION) ?: 0L)
        if (sourceKey != detailsSource) {
            detailsSource = sourceKey
            detailsJob?.cancel()
            details = AudioDetails()
            sourceKey.first?.let { uri ->
                detailsJob = viewModelScope.launch {
                    val result = try { readAudioDetails(app, uri) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { AudioDetails() }
                    if (detailsSource == sourceKey) { details = result; publish() }
                }
            }
        }
        val duration = p.duration.takeIf { it > 0 } ?: 0L
        mutableState.value = PlaybackState(
            queue = queue, index = index,
            title = if (index in queue.indices) metadata.title?.toString() ?: queue[index].title else "",
            artist = if (index in queue.indices) metadata.artist?.toString().orEmpty() else "",
            currentUri = current?.sourceUri(),
            artworkVersion = current?.mediaMetadata?.extras?.getLong(ARTWORK_VERSION) ?: 0L,
            playing = p.isPlaying, playRequested = p.playWhenReady && p.playbackState != Player.STATE_ENDED,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            positionMs = if (queue.isEmpty()) 0L else p.currentPosition.coerceAtLeast(0),
            durationMs = duration, seekable = duration > 0 && p.isCurrentMediaItemSeekable,
            canNext = p.hasNextMediaItem(), canPrevious = queue.isNotEmpty(), shuffle = p.shuffleModeEnabled,
            repeat = when (p.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatSetting.ALL
                Player.REPEAT_MODE_ONE -> RepeatSetting.ONE
                else -> RepeatSetting.OFF
            }, error = error ?: p.playerError?.let { "Unable to play this file (" + it.errorCodeName + ")." }, connected = true,
            sleepRemainingMs = remainingSleepMs(SleepTimer.state.value, SystemClock.elapsedRealtime()),
            album = metadata.albumTitle?.toString().orEmpty(), details = details
        )
    }
    override fun onCleared() {
        closed = true
        importJob?.cancel()
        pending = null
        detailsJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        controller?.removeListener(playerListener)
        controller = null
        queueOwner=null;queueTimeline=null;cachedQueue=emptyList()
        connection?.let { MediaController.releaseFuture(it) }
        connection = null
        super.onCleared()
    }
}
