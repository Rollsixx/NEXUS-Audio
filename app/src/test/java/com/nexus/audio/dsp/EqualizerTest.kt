package com.nexus.audio.dsp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class EqualizerTest {
    @Test fun graphicModesHaveIndependentFixedBands() {
        val initial=EqSettings()
        assertEquals(10,initial.graphic10.size)
        assertEquals(31,initial.graphic31.size)
        val edited=initial.withBands(initial.bands.mapIndexed { i,b->if(i==0)b.copy(gainDb=6f) else b })
        assertEquals(6f,edited.graphic10[0].gainDb,0f)
        assertEquals(0f,edited.copy(mode=EqMode.GRAPHIC_31).bands[0].gainDb,0f)
        assertEquals(6f,edited.copy(mode=EqMode.GRAPHIC_10).bands[0].gainDb,0f)
    }
    @Test fun peakingFilterMatchesCenterGain() {
        for(gain in listOf(-12f,6f,15f)) {
            val filter=Biquad.design(EqBand(frequency=1000f,gainDb=gain,q=2f),48000)!!
            assertEquals(gain.toDouble(),filter.magnitudeDb(1000.0,48000),.0001)
        }
    }
    @Test fun shelvesShapeOppositeEnds() {
        val low=Biquad.design(EqBand(FilterType.LOW_SHELF,500f,6f),48000)!!
        val high=Biquad.design(EqBand(FilterType.HIGH_SHELF,4000f,6f),48000)!!
        assertTrue(low.magnitudeDb(20.0,48000)>5.9)
        assertTrue(abs(low.magnitudeDb(10000.0,48000))<.1)
        assertTrue(high.magnitudeDb(20000.0,48000)>5.9)
        assertTrue(abs(high.magnitudeDb(100.0,48000))<.1)
    }
    @Test fun passAndNotchFiltersHaveExpectedResponse() {
        val lp=Biquad.design(EqBand(FilterType.LOW_PASS,1000f,q=.7071068f),48000)!!
        val hp=Biquad.design(EqBand(FilterType.HIGH_PASS,1000f,q=.7071068f),48000)!!
        val notch=Biquad.design(EqBand(FilterType.NOTCH,1000f,q=2f),48000)!!
        assertEquals(-3.0103,lp.magnitudeDb(1000.0,48000),.001)
        assertEquals(-3.0103,hp.magnitudeDb(1000.0,48000),.001)
        assertTrue(lp.magnitudeDb(10000.0,48000)<-30)
        assertTrue(hp.magnitudeDb(100.0,48000)<-30)
        assertTrue(notch.magnitudeDb(1000.0,48000)<-80)
    }
    @Test fun bypassAndNyquistGuard() {
        assertNull(Biquad.design(EqBand(gainDb=6f,enabled=false),48000))
        assertNull(Biquad.design(EqBand(frequency=20000f,gainDb=6f),32000))
        assertNull(Biquad.design(EqBand(gainDb=0f),48000))
        assertTrue(eqResponse(EqSettings(enabled=false),48000).all { it.second==0f })
    }
    @Test fun filterDesignStaysStableAcrossValidRanges() {
        for(rate in listOf(8000,44100,48000,96000,192000)) for(type in FilterType.entries)
            for(f in listOf(20f,1000f,20000f).filter { it<rate*.5 })
                for(q in listOf(.1f,1f,10f)) for(gain in listOf(-15f,15f)){
                    val filter=Biquad.design(EqBand(type,f,gain,q),rate)!!
                    assertTrue(filter.magnitudeDb(f.toDouble(),rate).isFinite())
                    assertTrue(abs(filter.a2)<1)
                }
    }
    @Test fun cascadedResponseAndHeadroomIncludeAllActiveBoosts() {
        val eq=EqSettings(enabled=true,mode=EqMode.PARAMETRIC,parametric=listOf(
            EqBand(gainDb=6f),EqBand(gainDb=3f),EqBand(gainDb=9f,enabled=false),EqBand(gainDb=-6f)))
        assertEquals(9f,eq.boostBoundDb,0f)
        val settings=DspSettings(enabled=true,preampDb=2f,eq=eq)
        assertEquals(11f,settings.headroomDb,.001f)
        assertEquals(0f,settings.copy(autoHeadroom=false).headroomDb,0f)
        assertTrue(EqBand(FilterType.LOW_PASS,q=4f).maximumBoostDb()>12f)
    }
    @Test fun processorAppliesFilterAndReturnsToBypass() {
        val processor=EqProcessor(48000,2)
        val eq=EqSettings(enabled=true,mode=EqMode.PARAMETRIC,parametric=listOf(EqBand(gainDb=6f)))
        processor.configure(eq,true)
        var inputPower=0.0;var outputPower=0.0
        repeat(12000){i->
            val x=(.1*sin(2*PI*1000*i/48000)).toFloat()
            val frame=floatArrayOf(x,0f);processor.process(frame)
            assertEquals(0f,frame[1],0f)
            if(i>=6000){inputPower+=x*x;outputPower+=frame[0]*frame[0]}
        }
        assertEquals(6.0,10*log10(outputPower/inputPower),.03)
        processor.configure(eq.copy(enabled=false),true)
        repeat(3000){processor.process(floatArrayOf(.1f,.2f))}
        val frame=floatArrayOf(.1f,-.2f);processor.process(frame)
        assertArrayEquals(floatArrayOf(.1f,-.2f),frame,0f)
    }
    @Test fun repeatedChangesKeepFiniteOutput() {
        val processor=EqProcessor(48000,2)
        repeat(100){i->
            val eq=EqSettings(enabled=true,mode=EqMode.PARAMETRIC,parametric=listOf(EqBand(FilterType.PEAK,20f+i*50,if(i%2==0)12f else -12f,10f)))
            processor.configure(eq,true)
            repeat(100){val frame=floatArrayOf(.2f,-.1f);processor.process(frame);assertTrue(frame.all(Float::isFinite))}
        }
    }
}
