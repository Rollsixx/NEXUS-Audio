package com.nexus.audio.metadata

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TagWriterTest {
    @Test fun validatesNumericTags() {
        assertNull(validateTags(mapOf(TagField.TRACK to "2/10",TagField.DISC to "1/2",TagField.YEAR to "2024")))
        assertNotNull(validateTags(mapOf(TagField.TRACK to "12/10")))
        assertNotNull(validateTags(mapOf(TagField.YEAR to "twenty")))
        assertNull(validateTags(mapOf(TagField.ARTIST to "")))
    }
    @Test fun rejectsUnsafeNames() {
        assertNull(safeName("../escape","mp3"))
        assertNull(safeName("bad/name","flac"))
        assertEquals("Song.mp3",safeName("Song","mp3"))
    }
    @Test fun mp3PayloadRemainsIdenticalAcrossRewrites() {
        val dir=kotlin.io.path.createTempDirectory("nexus-mp3").toFile()
        try {
            val source=File(dir,"original.mp3")
            val edited=File(dir,"edited.mp3")
            val second=File(dir,"second.mp3")
            source.writeBytes(byteArrayOf(0xff.toByte(),0xfb.toByte())+ByteArray(1000){ (it%127).toByte() })
            val hash=TagWriter.payloadHash(source,"mp3")
            assertEquals(hash,TagWriter.rewrite(source,edited,"mp3",TagChanges(mapOf(TagField.TITLE to "Edited",TagField.ARTIST to "Artist"))))
            assertEquals(hash,TagWriter.payloadHash(edited,"mp3"))
            TagWriter.rewrite(edited,second,"mp3",TagChanges(mapOf(TagField.TITLE to "New")))
            assertEquals(hash,TagWriter.payloadHash(second,"mp3"))
            assertEquals(1002L,source.length())
        } finally { dir.deleteRecursively() }
    }
    @Test fun flacPayloadRemainsIdenticalAfterMetadataChanges() {
        val dir=kotlin.io.path.createTempDirectory("nexus-flac").toFile()
        try {
            val source=File(dir,"original.flac")
            val edited=File(dir,"edited.flac")
            val second=File(dir,"second.flac")
            source.writeBytes("fLaC".toByteArray()+byteArrayOf(0x80.toByte(),0,0,34)+ByteArray(34)+ByteArray(100){it.toByte()})
            val hash=TagWriter.payloadHash(source,"flac")
            TagWriter.rewrite(source,edited,"flac",TagChanges(mapOf(TagField.TITLE to "Edited",TagField.TRACK to "2/10")))
            assertEquals(hash,TagWriter.payloadHash(edited,"flac"))
            TagWriter.rewrite(edited,second,"flac",TagChanges(mapOf(TagField.TITLE to "")))
            assertEquals(hash,TagWriter.payloadHash(second,"flac"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun unsupportedId3HeaderIsRejected() {
        val dir=kotlin.io.path.createTempDirectory("nexus-invalid").toFile()
        try {
            val source=File(dir,"invalid.mp3")
            source.writeBytes("ID3".toByteArray()+byteArrayOf(3,0,0x80.toByte(),0,0,0,0)+ByteArray(20))
            assertTrue(runCatching { TagWriter.rewrite(source,File(dir,"out.mp3"),"mp3",TagChanges(mapOf(TagField.TITLE to "New"))) }.isFailure)
        } finally { dir.deleteRecursively() }
    }
}
