package com.nexus.audio.lyrics

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class LyricsParserTest {
    @Test fun parsesMultipleStampsAndOffsets() {
        val lyrics=LyricsParser.parse("[ar:Artist]\n[offset:+250]\n[00:05.50][00:10.005]Example\n[00:01]Start")
        assertTrue(lyrics.synchronized)
        assertEquals(listOf(1000L,5500L,10005L),lyrics.lines.map { it.timeMs })
        assertEquals(1,lyrics.activeIndex(5250))
        assertEquals(5250L,lyrics.seekTime(1,0))
        assertEquals(5000L,lyrics.seekTime(1,250))
    }
    @Test fun plainTextAndBeforeFirstLine() {
        assertFalse(LyricsParser.parse("First line\nSecond line").synchronized)
        assertEquals(-1,LyricsParser.parse("[00:02]Start").activeIndex(100))
    }
    @Test fun enhancedWords() {
        val lyrics=LyricsParser.parse("[00:01.00]<00:01.00>One <00:02.00>two")
        assertEquals("One two",lyrics.lines.single().text)
        assertEquals(listOf(1000L,2000L),lyrics.lines.single().words.map { it.timeMs })
    }
    @Test fun readsId3UnsynchronizedLyrics() {
        val body=byteArrayOf(3,101,110,103,0)+"Example lyrics".toByteArray()
        val frame="USLT".toByteArray()+byteArrayOf(0,0,0,body.size.toByte(),0,0)+body
        val tag="ID3".toByteArray()+byteArrayOf(3,0,0,0,0,0,frame.size.toByte())+frame
        assertEquals("Example lyrics",EmbeddedLyrics.extract(ByteArrayInputStream(tag)))
    }
    @Test fun truncatedTagIsIgnored() {
        assertNull(EmbeddedLyrics.extract(ByteArrayInputStream("ID3".toByteArray())))
    }
}
