package com.nexus.audio.qa

import com.nexus.audio.library.*
import com.nexus.audio.dsp.*
import com.nexus.audio.performance.PerformanceRuntime
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class RegressionTest{
    private fun track(i:Int)=LibraryTrack("content://media/external/audio/media/$i","Track "+i.toString().padStart(5,'0'),"Artist "+i%100,"Album "+i%200,"Genre","Music","$i.mp3",180000,i.toLong(),1,1000,"audio/mpeg",2026,i%10,albumId=(i%200+1).toLong(),volume="external")
    @Test fun tenThousandTracksDeduplicateSearchSortAndGroup(){
        val library=(0 until 10000).map(::track)
        val input=library+library.take(100)
        val hidden=library.take(10).map{it.uri}.toSet()
        val visible=visibleTracks(input,"",hidden,false,LibrarySort.TITLE,false)
        assertEquals(9990,visible.size)
        assertEquals(library[10].uri,visible.first().uri)
        assertEquals(library.last().uri,visible.last().uri)
        assertEquals(100,groupTracks(visible,LibraryCategory.ARTISTS).size)
        assertEquals(9990,groupTracks(visible,LibraryCategory.ALBUMS).sumOf{it.tracks.size})
        assertEquals(10,visibleTracks(input,"",hidden,true,LibrarySort.TITLE,true).size)
        assertEquals(listOf(library[1234].uri),visibleTracks(input,"track 01234",hidden,false,LibrarySort.TITLE,false).map{it.uri})
    }
    @Test fun sustainedFilterAndFirRemainFinite(){
        for(rate in listOf(44100,48000,96000,192000)){
            val fir=FirFilter(ImpulseResponse(rate,List(512){if(it==0).5f else .0001f}),2)
            val dsp=DspCore(rate,2)
            dsp.configure(DspSettings(enabled=true,bassDb=8f,compressor=true,limiter=true))
            val frame=FloatArray(2)
            repeat(8192){i->
                val s=sin(2*PI*1000*i/rate).toFloat()
                frame[0]=fir.process(0,s);frame[1]=fir.process(1,-s)
                dsp.process(frame)
                assertTrue(frame.all{it.isFinite() && abs(it)<=1f})
            }
        }
    }
    @Test fun diagnosticCountersAdvanceOnlyForValidBuffers(){
        val before=PerformanceRuntime.snapshot()
        PerformanceRuntime.processed(1000000,480,48000)
        PerformanceRuntime.processed(1000000,0,48000)
        PerformanceRuntime.underrun(50)
        val after=PerformanceRuntime.snapshot()
        assertEquals(before.processedBuffers+1,after.processedBuffers)
        assertEquals(before.audioNs+10000000,after.audioNs)
        assertEquals(before.processingNs+1000000,after.processingNs)
        assertEquals(before.underruns+1,after.underruns)
        assertEquals(50L,after.lastUnderrunGapMs)
    }
}
