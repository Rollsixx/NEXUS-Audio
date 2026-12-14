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
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nexus.audio.MainActivity
import com.nexus.audio.dsp.DspRuntime
import com.nexus.audio.dsp.DspRenderersFactory

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var store: SessionStore
    private val handler = Handler(Looper.getMainLooper())
    private val sleepCheck = object : Runnable {
        override fun run() {
            if (SleepTimer.consumeExpired()) player.pause()
            handler.postDelayed(this, 1000L)
        }
    }
    private val checkpoint = object : Runnable {
        override fun run() {
            if (player.isPlaying) store.save(player)
            handler.postDelayed(this, 5000)
        }
    }
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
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
        player = ExoPlayer.Builder(this, DspRenderersFactory(this)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        store.load()?.let { saved ->
            player.repeatMode = saved.repeat
            player.shuffleModeEnabled = saved.shuffle
            if (saved.tracks.isNotEmpty()) player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
            // Restoring the session must never start audio without a user play action.
            player.playWhenReady = false
        }
        player.addListener(listener)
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
        handler.postDelayed(checkpoint, 5000)
        handler.post(sleepCheck)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.uid == applicationInfo.uid || controllerInfo.isTrusted) session else null

    override fun onDestroy() {
        handler.removeCallbacks(checkpoint)
        handler.removeCallbacks(sleepCheck)
        SleepTimer.cancel()
        if (::player.isInitialized) {
            player.removeListener(listener)
            store.save(player)
            session?.release()
            session = null
            player.release()
            DspRuntime.clearMeters()
        }
        super.onDestroy()
    }
}
