package com.nexus.audio.dsp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class DspCoreTest {
    @Test fun bypassPreservesSamplesExactly() {
        val core=DspCore(48000,2)
        core.configure(DspSettings(enabled=false,preampDb=6f,bassDb=12f,mono=true,compressor=true))
        val frame=floatArrayOf(-1f,32767f/32768f)
        val expected=frame.copyOf()
        core.process(frame)
        assertArrayEquals(expected,frame,0f)
    }
    @Test fun multichannelPassesThrough() {
        val core=DspCore(48000,6)
        core.configure(DspSettings(enabled=true,preampDb=6f,mono=true))
        val frame=floatArrayOf(.1f,.2f,.3f,.4f,.5f,.6f)
        val expected=frame.copyOf()
        core.process(frame)
        assertArrayEquals(expected,frame,0f)
    }
    @Test fun preampSettlesToExpectedGain() {
        val core=DspCore(48000,1)
        core.configure(DspSettings(enabled=true,preampDb=-6f,limiter=false))
        val frame=floatArrayOf(.5f)
        repeat(12000){frame[0]=.5f;core.process(frame)}
        assertEquals(.5f*dbGain(-6f),frame[0],.001f)
    }
    @Test fun monoAndBalanceOperateOnStereo() {
        val core=DspCore(48000,2)
        core.configure(DspSettings(enabled=true,mono=true,balance=-1f,limiter=false))
        val frame=floatArrayOf(.6f,.2f)
        repeat(12000){frame[0]=.6f;frame[1]=.2f;core.process(frame)}
        assertEquals(.4f,frame[0],.001f)
        assertEquals(0f,frame[1],.001f)
    }
    @Test fun limiterBoundsSamplePeaks() {
        val core=DspCore(48000,2)
        val s=DspSettings(enabled=true,preampDb=6f,autoHeadroom=false,ceilingDb=-3f)
        core.configure(s)
        val frame=floatArrayOf(1f,-.9f)
        repeat(12000) {
            frame[0]=1f;frame[1]=-.9f;core.process(frame)
            assertTrue(frame.all { abs(it)<=dbGain(-3f)+.00001f })
        }
        assertTrue(core.limiterDb()>0f)
        assertEquals(0L,core.clipped)
    }
    @Test fun compressorReducesSteadySignal() {
        val core=DspCore(48000,1)
        core.configure(DspSettings(enabled=true,compressor=true,thresholdDb=-20f,ratio=4f,attackMs=1f,limiter=false))
        val frame=floatArrayOf(.8f)
        repeat(24000){frame[0]=.8f;core.process(frame)}
        val expected=.8f*(.8f/dbGain(-20f)).pow(1f/4f-1f)
        assertEquals(expected,frame[0],.002f)
        assertTrue(core.reductionDb()>10f)
    }
    @Test fun automaticHeadroomAndInvalidValues() {
        val s=DspSettings(enabled=true,preampDb=3f,bassDb=6f,width=2f)
        assertEquals(9f+20f*log10(2f),s.headroomDb,.001f)
        assertEquals(0f,DspSettings(preampDb=Float.NaN).sanitized().preampDb,0f)
        assertEquals(12f,DspSettings(ratio=99f).sanitized().ratio,0f)
    }
    @Test fun fftFindsOneKilohertzTone() {
        val spectrum=Spectrum(48000)
        repeat(2048){spectrum.add((.5*sin(2*PI*1000*it/48000)).toFloat())}
        val bands=spectrum.analyze()
        val dominant=bands.indices.maxByOrNull { bands[it] }!!
        assertTrue(spectrum.frequencies[dominant] in 800f..1250f)
        assertTrue(bands[dominant] in -10f..-3f)
        assertEquals(24,bands.size)
    }
}
