package com.nexus.audio.dsp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AudiophileTest {
    @Test fun parsesTrackAndAlbumTags() {
        val t=ReplayTags.parse(mapOf("replaygain_track_gain" to "-6.2 dB","REPLAYGAIN_ALBUM_GAIN" to "-3.5 dB",
            "REPLAYGAIN_TRACK_PEAK" to "0.94","REPLAYGAIN_ALBUM_PEAK" to "1.1"))
        assertEquals(-6.2f,t.trackGain!!,.001f)
        assertEquals(-3.5f,t.albumGain!!,.001f)
        assertEquals(.94f,t.trackPeak!!,.001f)
        assertEquals(1.1f,t.albumPeak!!,.001f)
    }
    @Test fun missingAndInvalidTagsAreIgnored() {
        val t=ReplayTags.parse(mapOf("REPLAYGAIN_TRACK_GAIN" to "NaN","REPLAYGAIN_TRACK_PEAK" to "-1"))
        assertNull(t.trackGain);assertNull(t.trackPeak)
        assertEquals(0f,t.gain(AudiophileSettings(replayGain=ReplayGainMode.TRACK,replayPreampDb=6f)),0f)
    }
    @Test fun albumModeFallsBackToTrackGain() {
        val t=ReplayTags(trackGain=-4f)
        assertEquals(-2f,t.gain(AudiophileSettings(replayGain=ReplayGainMode.ALBUM,replayPreampDb=2f)),0f)
    }
    @Test fun taggedPeakLimitsPositiveGain() {
        val t=ReplayTags(trackGain=6f,trackPeak=.8f)
        assertEquals(-20f*log10(.8f),t.gain(AudiophileSettings(replayGain=ReplayGainMode.TRACK)),.001f)
        assertEquals(6f,t.gain(AudiophileSettings(replayGain=ReplayGainMode.TRACK,preventClipping=false)),0f)
    }
    @Test fun unprocessedAndOffDisableNormalization() {
        val t=ReplayTags(trackGain=6f)
        assertEquals(0f,t.gain(AudiophileSettings()),0f)
        assertEquals(0f,t.gain(AudiophileSettings(unprocessed=true,replayGain=ReplayGainMode.TRACK)),0f)
    }
    @Test fun quantizerSaturatesAtIntegerBounds() {
        val q=PcmQuantizer()
        for(bits in listOf(16,24,32)){
            val scale=1L shl (bits-1)
            assertEquals(scale-1,q.quantize(2f,bits,false))
            assertEquals(-scale,q.quantize(-2f,bits,false))
            assertEquals(scale/2,q.quantize(.5f,bits,false))
            assertEquals(0L,q.quantize(Float.NaN,bits,false))
        }
    }
    @Test fun triangularDitherIsBoundedAndNearZeroMean() {
        val q=PcmQuantizer()
        var total=0L;var nonzero=0
        repeat(100000){
            val x=q.quantize(0f,16,true)
            assertTrue(x in -1L..1L)
            total+=x;if(x!=0L)nonzero++
        }
        assertTrue(abs(total)<1000)
        assertTrue(nonzero in 15000..35000)
    }
    @Test fun floatCorePreservesRangeWithoutPcm16Clamp() {
        val core=DspCore(96000,1,1f)
        core.configure(DspSettings(enabled=true,limiter=false))
        val frame=floatArrayOf(1f)
        core.process(frame)
        assertEquals(1f,frame[0],0f)
        assertEquals(0L,core.clipped)
    }
}
