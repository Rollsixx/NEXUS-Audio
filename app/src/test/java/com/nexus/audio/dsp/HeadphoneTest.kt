package com.nexus.audio.dsp

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HeadphoneTest {
    @Test fun importsParametricAutoEq() {
        val p=AutoEqText.parse("Preamp: -5.5 dB\nFilter 1: ON PK Fc 1000 Hz Gain 4 dB Q 1.2\nFilter 2: OFF PK Fc 500 Hz Gain -3 dB Q 2","a","Test")
        assertEquals(-5.5f,p.preampDb,0f)
        assertEquals(2,p.bands.size)
        assertEquals(1000f,p.bands[0].frequency,0f)
        assertFalse(p.bands[1].enabled)
    }
    @Test fun rejectsUnsupportedAutoEq() {
        assertTrue(runCatching{AutoEqText.parse("GraphicEQ: 20 5; 100 2","a","Test")}.isFailure)
        assertTrue(runCatching{AutoEqText.parse("Filter 1: ON PK Fc 1000 Hz Gain 99 dB Q 1","a","Test")}.isFailure)
    }
    @Test fun firConvolvesWithIndependentChannels() {
        val fir=FirFilter(ImpulseResponse(48000,listOf(.5f,.25f),listOf(1f,-.5f)),2)
        assertEquals(.5f,fir.process(0,1f),0f)
        assertEquals(0f,fir.process(1,0f),0f)
        assertEquals(.25f,fir.process(0,0f),0f)
        assertEquals(1f,fir.process(1,1f),0f)
        assertEquals(-.5f,fir.process(1,0f),0f)
    }
    @Test fun routeSwitchNeverFallsBackToUnassignedProfile() {
        val p=HeadphoneProfile("a","Test")
        val s=HeadphoneState(true,true,true,"a",listOf(p),mapOf("usb" to "a"))
        assertEquals(p,s.resolve("usb"))
        assertNull(s.resolve("speaker"))
        assertNull(s.resolve(null))
        assertEquals(p,s.copy(automatic=false).resolve(null))
        assertNull(s.copy(enabled=false).resolve("usb"))
    }
    @Test fun correctionHeadroomAccountsForFirOnlyAtMatchingRate() {
        val p=HeadphoneProfile("a","Test",listOf(EqBand(gainDb=6f)),-3f,ImpulseResponse(48000,listOf(1f,1f)))
        assertEquals(3f,p.headroom(44100),.001f)
        assertEquals(9.0206f,p.headroom(48000),.001f)
    }
    @Test fun wavImportReadsShortPcm16() {
        val b=ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(40).put("WAVEfmt ".toByteArray()).putInt(16)
        b.putShort(1.toShort()).putShort(1.toShort()).putInt(48000).putInt(96000).putShort(2.toShort()).putShort(16.toShort())
        b.put("data".toByteArray()).putInt(4).putShort(16384.toShort()).putShort((-8192).toShort())
        val ir=ImpulseWav.parse(b.array())
        assertEquals(listOf(.5f,-.25f),ir.left)
        assertEquals(ir.left,ir.right)
    }
    @Test fun correctionAppliesProfileAndBypasses() {
        val processor=HeadphoneProcessor(48000,1)
        processor.configure(HeadphoneProfile("a","Test",preampDb=-6f),true)
        val frame=floatArrayOf(.5f)
        repeat(2000){frame[0]=.5f;processor.process(frame)}
        assertEquals(.5f*dbGain(-6f),frame[0],.001f)
        processor.configure(null,true);frame[0]=.5f;processor.process(frame)
        assertEquals(.5f,frame[0],0f)
    }
}
