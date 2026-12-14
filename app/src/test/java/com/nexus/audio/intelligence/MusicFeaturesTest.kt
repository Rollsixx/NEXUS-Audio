package com.nexus.audio.intelligence

import com.nexus.audio.library.LibraryTrack
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class MusicFeaturesTest {
    @Test fun periodicOnsetsEstimateTempo() {
        val onsets=List(1200){if(it%12==0)1.0 else 0.0}
        val estimate=estimateTempo(onsets,.04)
        assertEquals(125.0,estimate.value!!,.2)
        assertTrue(estimate.confidence>.9)
    }
    @Test fun silenceDoesNotInventTempoOrKey() {
        assertNull(estimateTempo(List(300){0.0},.04).value)
        assertNull(estimateKey(DoubleArray(12)).value)
    }
    @Test fun majorProfileRecognized() {
        val profile=doubleArrayOf(6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88)
        assertEquals("C major",estimateKey(profile).value)
    }
    @Test fun stereoRmsAndPeakUseBothChannels() {
        val a=FeatureAnalyzer(8000,2)
        repeat(8000){a.add(floatArrayOf(.5f,-.5f))}
        val result=a.finish("test",1,2)
        assertEquals(-6.0206,result.rmsDb,.001)
        assertEquals(-6.0206,result.peakDb,.001)
        assertEquals(1.0,result.seconds,0.0)
        assertEquals(0.0,result.crestDb,.001)
        assertTrue(result.matches(1,2))
        assertFalse(result.matches(2,2))
    }
    @Test fun spectralBalanceIdentifiesBassTone() {
        val a=FeatureAnalyzer(12000,1)
        repeat(12000){i->a.add(floatArrayOf((.5*sin(2*PI*100*i/12000)).toFloat()))}
        val result=a.finish("test",1,2)
        assertTrue(result.bass>.95)
        assertEquals(1.0,result.bass+result.mid+result.treble,.001)
        assertEquals(3.0103,result.crestDb,.01)
    }
    private fun track(id:String)=LibraryTrack(id,id,"Artist","Album","Genre","Music",id+".mp3",120000,0,1,2,"audio/mpeg",0,0)
    private fun feature(id:String,energy:Double,bpm:Double?)=MusicAnalysis(id,1,2,120.0,bpm,.8,"C major",.1,-20.0,-5.0,15.0,energy,.4,.4,.2,0)
    @Test fun smartMixRanksAndExcludesStaleResults() {
        val tracks=listOf(track("a"),track("b"),track("c"))
        val features=mapOf("a" to feature("a",.2,90.0),"b" to feature("b",.8,150.0),"c" to feature("c",.9,180.0).copy(modified=0))
        assertEquals(listOf("b","a"),smartTracks(tracks,features,SmartMix.ENERGY,null).map{it.uri})
        assertEquals(listOf("a","b"),smartTracks(tracks,features,SmartMix.CALM,null).map{it.uri})
        assertEquals(listOf("b"),smartTracks(tracks,features,SmartMix.SIMILAR,"a").map{it.uri})
        assertTrue(smartTracks(tracks,features,SmartMix.SIMILAR,"c").isEmpty())
    }
}
