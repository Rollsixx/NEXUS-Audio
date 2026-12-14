package com.nexus.audio.qa

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nexus.audio.dsp.DspRenderersFactory
import com.nexus.audio.dsp.OutputInspector
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.*

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class PlaybackIntegrationTest {
    @Test fun pcmPlaybackSeekAndReleaseTwice(){
        val inst=InstrumentationRegistry.getInstrumentation()
        val c=inst.targetContext
        val dir=File(c.cacheDir,"qa19-playback").apply{mkdirs()}
        val wav=File(dir,"tone.wav")
        val rate=48000;val frames=rate*3;val bytes=frames*4
        val b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36+bytes).put("WAVEfmt ".toByteArray()).putInt(16)
        b.putShort(1.toShort()).putShort(2.toShort()).putInt(rate).putInt(rate*4).putShort(4.toShort()).putShort(16.toShort())
        b.put("data".toByteArray()).putInt(bytes)
        repeat(frames){i->val v=(2000*sin(2*PI*440*i/rate)).toInt().toShort();b.putShort(v).putShort(v)}
        wav.writeBytes(b.array())
        try{
            repeat(2){
                var player:ExoPlayer?=null
                val ready=CountDownLatch(1);val playing=CountDownLatch(1)
                var failure:PlaybackException?=null
                val inspector=OutputInspector(c)
                try{
                    inst.runOnMainSync{
                        val p=ExoPlayer.Builder(c,DspRenderersFactory(c,inspector)).build()
                        player=p
                        p.addListener(object:Player.Listener{
                            override fun onPlaybackStateChanged(state:Int){if(state==Player.STATE_READY)ready.countDown()}
                            override fun onIsPlayingChanged(value:Boolean){if(value)playing.countDown()}
                            override fun onPlayerError(error:PlaybackException){failure=error;ready.countDown();playing.countDown()}
                        })
                        p.volume=0f
                        p.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(wav)))
                        p.prepare()
                    }
                    assertTrue("PCM prepare timeout",ready.await(20,TimeUnit.SECONDS))
                    assertNull(failure)
                    inst.runOnMainSync{val p=requireNotNull(player);assertEquals(3000L,p.duration);p.seekTo(500);p.play()}
                    assertTrue("PCM play timeout",playing.await(20,TimeUnit.SECONDS))
                    assertNull(failure)
                    inst.runOnMainSync{val p=requireNotNull(player);p.pause();assertTrue(p.currentPosition>=500)}
                }finally{inst.runOnMainSync{player?.release();inspector.clear()}}
            }
        }finally{dir.deleteRecursively()}
    }
}
