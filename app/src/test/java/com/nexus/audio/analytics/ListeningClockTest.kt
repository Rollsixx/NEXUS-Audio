package com.nexus.audio.analytics

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ListeningClockTest {
    private val zone=ZoneId.of("Asia/Manila")
    private val wall=Instant.parse("2026-12-14T04:00:00Z").toEpochMilli()
    private val track=ListeningTrack("a","content://music/a","Song","Artist","Album",180000)
    private val other=track.copy(itemId="b",uri="content://music/b")
    @Test fun pausesExcludeElapsedTimeAndCountPlayOnce(){
        val clock=ListeningClock()
        fun observe(ms:Long,playing:Boolean)=clock.observe(track,playing,ms,wall+ms,zone)
        assertTrue(observe(0,true).isEmpty())
        assertEquals(10000L,observe(10000,true).sumOf{it.millis})
        assertEquals(10000L,observe(20000,false).sumOf{it.millis})
        assertTrue(observe(30000,true).isEmpty())
        val reached=observe(40000,true)
        assertEquals(10000L,reached.sumOf{it.millis})
        assertEquals(1,reached.sumOf{it.plays})
        assertEquals(0,observe(50000,true).sumOf{it.plays})
    }
    @Test fun manualEarlyTransitionCountsSkipAndNewSession(){
        var n=0
        val clock=ListeningClock{ (++n).toString() }
        clock.observe(track,true,0,wall,zone)
        val skipped=clock.observe(other,true,5000,wall+5000,zone,Transition.MANUAL)
        assertEquals(5000L,skipped.sumOf{it.millis})
        assertEquals(1,skipped.sumOf{it.skips})
        assertTrue(skipped.all{it.session=="1"})
        val next=clock.observe(other,true,10000,wall+10000,zone)
        assertEquals("2",next.single().session)
    }
    @Test fun automaticRepeatCreatesNewSessionWithoutSkip(){
        var n=0
        val clock=ListeningClock{ (++n).toString() }
        clock.observe(track,true,0,wall,zone)
        val repeated=clock.observe(track,true,5000,wall+5000,zone,Transition.AUTOMATIC)
        assertEquals(0,repeated.sumOf{it.skips})
        assertEquals("1",repeated.single().session)
        assertEquals("2",clock.observe(track,true,10000,wall+10000,zone).single().session)
    }
    @Test fun shortTracksUseHalfDurationAndQualifiedPlaysAreNotSkips(){
        val short=track.copy(durationMs=8000)
        val clock=ListeningClock()
        clock.observe(short,true,0,wall,zone)
        val reached=clock.observe(short,true,4000,wall+4000,zone)
        assertEquals(1,reached.sumOf{it.plays})
        val next=clock.observe(other,true,5000,wall+5000,zone,Transition.MANUAL)
        assertEquals(0,next.sumOf{it.skips})
        assertEquals(30000L,playThreshold(-1))
    }
    @Test fun midnightSplitsListeningAcrossLocalDays(){
        val clock=ListeningClock()
        val midnight=Instant.parse("2026-12-14T16:00:00Z").toEpochMilli()
        clock.observe(track,true,0,midnight-2000,zone)
        val slices=clock.observe(track,true,5000,midnight+3000,zone)
        assertEquals(listOf("2026-12-14","2026-12-15"),slices.map{it.day})
        assertEquals(listOf(23,0),slices.map{it.hour})
        assertEquals(listOf(2000L,3000L),slices.map{it.millis})
    }
    @Test fun monotonicTimeIgnoresWallClockJumpAndCapsLongGap(){
        val clock=ListeningClock()
        clock.observe(track,true,0,wall,zone)
        assertEquals(5000L,clock.observe(track,true,5000,wall+3600000,zone).sumOf{it.millis})
        assertEquals(15000L,clock.observe(track,true,100000,wall+3700000,zone).sumOf{it.millis})
        clock.reset()
        assertTrue(clock.observe(track,true,200000,wall+3800000,zone).isEmpty())
    }
    @Test fun streakAndPeriodBoundaries(){
        val today=LocalDate.parse("2026-12-14")
        val days=listOf(today.minusDays(6),today.minusDays(5),today.minusDays(4),today.minusDays(2),today.minusDays(1))
        assertEquals(2 to 3,streaks(days,today))
        assertEquals(0 to 3,streaks(days,today.plusDays(2)))
        assertEquals(today.minusDays(6),ListeningPeriod.WEEK.start(today))
        assertEquals(today.minusDays(29),ListeningPeriod.MONTH.start(today))
        assertEquals(LocalDate.parse("2026-01-01"),ListeningPeriod.YEAR.start(today))
    }
    @Test fun csvQuotesAndEscapesSpreadsheetFormulas(){
        assertEquals("\"A, B\"",csvCell("A, B"))
        assertEquals("\"A \"\"quote\"\"\"",csvCell("A \"quote\""))
        assertEquals("\"'=1+1\"",csvCell("=1+1"))
        assertEquals("\"'  @test\"",csvCell("  @test"))
    }
}
