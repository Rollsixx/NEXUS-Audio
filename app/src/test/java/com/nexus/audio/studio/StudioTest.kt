package com.nexus.audio.studio

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class StudioTest {
    @Test fun gatesQuietBlocksAndSilence(){
        assertNull(gatedLoudness(listOf(0.0,1e-12)))
        assertEquals(-20.691,gatedLoudness(listOf(.01,.01,1e-5))!!,.0001)
    }
    @Test fun coherentStereoHasNoMonoLoss(){
        val a=StudioAccumulator(8000,2);val frame=FloatArray(2)
        repeat(8000){i->val v=(.5*sin(2*PI*1000*i/8000)).toFloat();frame[0]=v;frame[1]=v;a.add(frame)}
        val r=a.finish()
        assertEquals(1.0,r.correlation!!,.0001)
        assertEquals(0.0,r.monoLossDb!!,.0001)
        assertEquals(-9.0309,r.rms,.001)
        assertEquals(-6.0206,r.peak,.001)
        assertEquals(2,r.waveform.size)
        assertNotNull(r.loudnessEstimate)
    }
    @Test fun oppositePolarityCancelsInMono(){
        val a=StudioAccumulator(8000,2)
        repeat(4000){a.add(floatArrayOf(.25f,-.25f))}
        val r=a.finish()
        assertEquals(-1.0,r.correlation!!,.00001)
        assertTrue(r.monoLossDb!! < -100)
    }
    @Test fun cubicInterpolationCanFindIntersampleOvershoot(){
        assertTrue(cubic(0.0,1.0,1.0,0.0,.5)>1.0)
        val a=StudioAccumulator(8000,1)
        listOf(0f,1f,1f,0f).forEach{a.add(floatArrayOf(it))}
        val r=a.finish()
        assertTrue(r.truePeakEstimate>r.peak)
        assertNull(r.loudnessEstimate)
    }
    @Test fun midAndSideMonitoring(){
        val p=MonitorProcessor(48000,2)
        p.configure(MonitorSettings(MonitorMode.MID))
        val frame=floatArrayOf(.6f,.2f);p.process(frame)
        assertArrayEquals(floatArrayOf(.4f,.4f),frame,.00001f)
        p.configure(MonitorSettings(MonitorMode.SIDE))
        frame[0]=.6f;frame[1]=.2f;p.process(frame)
        assertArrayEquals(floatArrayOf(.2f,-.2f),frame,.00001f)
        p.configure(MonitorSettings())
        p.process(frame);assertArrayEquals(floatArrayOf(.2f,-.2f),frame,.00001f)
    }
    @Test fun scopeUsesObservedStereoSamples(){
        val scope=LiveScope(channels=2,rate=48000)
        repeat(4800){scope.add(floatArrayOf(.5f,-.5f))}
        val result=scope.snapshot(100)
        assertEquals(-1.0,result.correlation!!,.0001)
        assertEquals(-6.0206,result.rms,.001)
        assertTrue(result.points.isNotEmpty())
        assertEquals(100L,result.timestamp)
    }
    @Test fun scopeSilenceAndMonoDoNotInventCorrelation(){
        val silent=LiveScope(channels=2,rate=48000)
        repeat(4800){silent.add(floatArrayOf(0f,0f))}
        assertNull(silent.snapshot(100).correlation)
        val mono=LiveScope(channels=1,rate=48000)
        repeat(4800){mono.add(floatArrayOf(.5f))}
        val result=mono.snapshot(100)
        assertNull(result.correlation)
        assertEquals(-6.0206,result.rms,.001)
    }
    @Test fun loopBoundariesAndTrackIdentity(){
        val loop=LoopRegion("a",1000,2000)
        assertFalse(loop.shouldSeek("a",1999));assertTrue(loop.shouldSeek("a",2000));assertFalse(loop.shouldSeek("b",3000))
        assertTrue(runCatching{LoopRegion("a",1000,1200)}.isFailure)
    }
}
