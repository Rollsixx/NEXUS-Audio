package com.nexus.audio.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.nexus.audio.performance.PerformanceRuntime
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nexus.audio.MainActivity
import com.nexus.audio.dsp.DspRuntime
import com.nexus.audio.dsp.DspRenderersFactory
import com.nexus.audio.dsp.AudiophileRuntime
import com.nexus.audio.dsp.HeadphoneRuntime
import com.nexus.audio.dsp.OutputInspector
import com.nexus.audio.dsp.replayTags
import com.nexus.audio.dsp.ReplayTags
import androidx.media3.common.Tracks
import androidx.media3.common.PlaybackParameters
import com.nexus.audio.studio.StudioRuntime
import com.nexus.audio.analytics.ListeningRuntime
import com.nexus.audio.analytics.Transition
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var store: SessionStore
    private lateinit var inspector: OutputInspector
    private val serviceScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val audioDiagnostics=object:AnalyticsListener {
        override fun onAudioUnderrun(eventTime:AnalyticsListener.EventTime,bufferSize:Int,bufferSizeMs:Long,elapsedSinceLastFeedMs:Long){
            PerformanceRuntime.underrun(elapsedSinceLastFeedMs)
        }
    }
    private val sleepCheck = object : Runnable {
        override fun run() {
            if (SleepTimer.consumeExpired()) player.pause()
            if(SleepTimer.state.value!=null)handler.postDelayed(this, 1000L)
        }
    }
    private val loopCheck=object:Runnable {
        override fun run(){
            val loop=StudioRuntime.loop.value
            if(loop!=null){
                if(player.currentMediaItem?.mediaId!=loop.itemId || !player.isCurrentMediaItemSeekable || player.duration<loop.end)StudioRuntime.setLoop(null)
                else if(player.isPlaying && loop.shouldSeek(player.currentMediaItem?.mediaId,player.currentPosition))player.seekTo(loop.start)
            }
            if(StudioRuntime.loop.value!=null)handler.postDelayed(this,50L)
        }
    }
    private var listeningTransition=Transition.NONE
    private val checkpoint = object : Runnable {
        override fun run() {
            ListeningRuntime.observe(player)
            if (player.isPlaying) store.save(player)
            inspector.refresh()
            handler.postDelayed(this, 5000)
        }
    }
    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks:Tracks) { AudiophileRuntime.setTags(replayTags(tracks)) }
        override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int) {
            listeningTransition=if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)Transition.MANUAL else Transition.AUTOMATIC
            AudiophileRuntime.setTags(ReplayTags()); AudiophileRuntime.setTags(replayTags(player.currentTracks)) }
        override fun onEvents(player: Player, events: Player.Events) {
            val transition=listeningTransition;listeningTransition=Transition.NONE
            ListeningRuntime.observe(player,transition)
            if (SleepTimer.consumeExpired()) player.pause()
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                store.save(player)
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        DspRuntime.initialize(this)
        AudiophileRuntime.initialize(this)
        HeadphoneRuntime.initialize(this)
        ListeningRuntime.initialize(this)
        inspector=OutputInspector(this)
        player = ExoPlayer.Builder(this, DspRenderersFactory(this,inspector)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        (if(getSharedPreferences("nexus_ui",0).getBoolean("restore_queue",true))store.load() else null)?.let { saved ->
            player.repeatMode = saved.repeat
            player.shuffleModeEnabled = saved.shuffle
            if (saved.tracks.isNotEmpty()) player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
            // Restoring the session must never start audio without a user play action.
            player.playWhenReady = false
        }
        player.addListener(listener)
        player.addAnalyticsListener(audioDiagnostics)
        val openApp = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(openApp).setCallback(object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                if (controller.uid == applicationInfo.uid || controller.isTrusted)
                    super.onConnect(session, controller)
                else MediaSession.ConnectionResult.reject()

            override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
                if (controller.packageName != packageName || controller.uid != applicationInfo.uid)
                    return Futures.immediateFailedFuture(SecurityException("Only NEXUS Audio may add local files"))
                return try {
                    Futures.immediateFuture(mediaItems.map { item ->
                        val uri = item.sourceUri()?.let(Uri::parse)
                        require(uri != null && uri.scheme == "content") { "Only local content URIs are accepted" }
                        item.buildUpon().setUri(uri).build()
                    })
                } catch (e: IllegalArgumentException) { Futures.immediateFailedFuture(e) }
            }
        }).build()
        inspector.refresh()
        serviceScope.launch {
            var previous=AudiophileRuntime.settings.value.unprocessed
            AudiophileRuntime.settings.collect { value ->
                if(previous!=value.unprocessed){
                    previous=value.unprocessed
                    if(value.unprocessed)player.playbackParameters=PlaybackParameters.DEFAULT
                    if(player.mediaItemCount>0 && player.playbackState!=Player.STATE_IDLE){
                        val index=player.currentMediaItemIndex;val pos=player.currentPosition;val resume=player.playWhenReady
                        player.pause();player.stop();player.seekTo(index,pos);player.prepare();player.playWhenReady=resume
                    }
                    inspector.refresh()
                }
            }
        }
        serviceScope.launch { ListeningRuntime.enabled.collect { enabled -> if(enabled)ListeningRuntime.observe(player) } }
        handler.postDelayed(checkpoint, 5000)
        serviceScope.launch { SleepTimer.state.collect { deadline -> handler.removeCallbacks(sleepCheck);if(deadline!=null)handler.post(sleepCheck) } }
        serviceScope.launch { StudioRuntime.loop.collect { loop -> handler.removeCallbacks(loopCheck);if(loop!=null)handler.post(loopCheck) } }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.uid == applicationInfo.uid || controllerInfo.isTrusted) session else null

    override fun onDestroy() {
        handler.removeCallbacks(checkpoint)
        handler.removeCallbacks(sleepCheck)
        handler.removeCallbacks(loopCheck)
        StudioRuntime.leave()
        SleepTimer.cancel()
        serviceScope.cancel()
        if (::player.isInitialized) {
            ListeningRuntime.finish()
            player.removeListener(listener)
            player.removeAnalyticsListener(audioDiagnostics)
            store.save(player)
            session?.release()
            session = null
            player.release()
            DspRuntime.clearMeters()
            inspector.clear()
            AudiophileRuntime.clearInput()
            AudiophileRuntime.setTags(ReplayTags())
        }
        super.onDestroy()
    }
}
