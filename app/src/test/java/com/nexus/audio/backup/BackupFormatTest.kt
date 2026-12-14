package com.nexus.audio.backup

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupFormatTest {
    @Test fun knownSha256Vector(){
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",digest("abc".toByteArray()))
    }
    @Test fun multipleGroupsRoundTrip(){
        val data=linkedMapOf(BackupGroup.LYRICS to JSONObject().put("text","日本語 — lyrics"),BackupGroup.DSP to JSONObject().put("gain",-2.5))
        val restored=BackupFormat.decode(BackupFormat.encode(data))
        assertEquals(data.keys,restored.keys)
        assertEquals("日本語 — lyrics",restored.getValue(BackupGroup.LYRICS).getString("text"))
        assertEquals(-2.5,restored.getValue(BackupGroup.DSP).getDouble("gain"),0.0)
    }
    @Test fun selectiveArchiveKeepsOnlyChosenGroups(){
        val decoded=BackupFormat.decode(BackupFormat.encode(mapOf(BackupGroup.NOTES to JSONObject())))
        assertEquals(setOf(BackupGroup.NOTES),decoded.keys)
    }
    @Test fun modifiedPayloadIsRejected(){
        val bytes=BackupFormat.encode(mapOf(BackupGroup.NOTES to JSONObject().put("text","original")))
        val root=JSONObject(bytes.toString(Charsets.UTF_8))
        root.getJSONObject("groups").getJSONObject("NOTES").put("payload",JSONObject().put("text","changed").toString())
        assertTrue(runCatching{BackupFormat.decode(root.toString().toByteArray())}.isFailure)
    }
    @Test fun unsupportedVersionIsRejected(){
        val root=JSONObject(BackupFormat.encode(mapOf(BackupGroup.SETTINGS to JSONObject())).toString(Charsets.UTF_8))
        root.put("version",99)
        assertTrue(runCatching{BackupFormat.decode(root.toString().toByteArray())}.isFailure)
    }
    @Test fun unknownGroupIsRejected(){
        val root=JSONObject(BackupFormat.encode(mapOf(BackupGroup.DSP to JSONObject())).toString(Charsets.UTF_8))
        val g=root.getJSONObject("groups");g.put("UNKNOWN",g.remove("DSP"))
        assertTrue(runCatching{BackupFormat.decode(root.toString().toByteArray())}.isFailure)
    }
    @Test fun emptyArchiveAndOversizedInputAreRejected(){
        assertTrue(runCatching{BackupFormat.encode(emptyMap())}.isFailure)
        assertTrue(runCatching{BackupFormat.decode(byteArrayOf())}.isFailure)
        assertTrue(runCatching{readBounded(ByteArrayInputStream(ByteArray(11)),10)}.isFailure)
        assertEquals(10,readBounded(ByteArrayInputStream(ByteArray(10)),10).size)
    }
}
