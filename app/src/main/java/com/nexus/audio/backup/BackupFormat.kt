package com.nexus.audio.backup

import org.json.JSONObject
import java.security.MessageDigest

enum class BackupGroup(val label:String){
    SETTINGS("Appearance, library preferences and playback queue"),
    PLAYLISTS("Playlists and favorites"),
    LYRICS("Imported lyrics and offsets"),
    DSP("DSP, audiophile settings and EQ presets"),
    HEADPHONES("Headphone profiles and device assignments"),
    ANALYTICS("Listening history and privacy"),
    NOTES("Production notes"),
    ANALYSIS("Cached music intelligence")
}
internal const val MAX_BACKUP_BYTES=32*1024*1024
internal fun digest(bytes:ByteArray):String=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
internal object BackupFormat{
    fun encode(groups:Map<BackupGroup,JSONObject>):ByteArray{
        require(groups.isNotEmpty())
        val data=JSONObject()
        groups.forEach{(group,payload)->
            val body=payload.toString()
            data.put(group.name,JSONObject().put("sha256",digest(body.toByteArray(Charsets.UTF_8))).put("payload",body))
        }
        return JSONObject().put("format","nexus-audio-backup").put("version",1).put("createdAt",System.currentTimeMillis())
            .put("groups",data).toString().toByteArray(Charsets.UTF_8).also{require(it.size<=MAX_BACKUP_BYTES){"Backup exceeds 32 MiB"}}
    }
    fun decode(bytes:ByteArray):Map<BackupGroup,JSONObject>{
        require(bytes.size in 1..MAX_BACKUP_BYTES){"Backup size unsupported"}
        val root=JSONObject(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
        require(root.getString("format")=="nexus-audio-backup" && root.getInt("version")==1){"Unsupported backup format or version"}
        val data=root.getJSONObject("groups")
        require(data.length() in 1..BackupGroup.entries.size)
        return data.keys().asSequence().associate{key->
            val group=BackupGroup.valueOf(key)
            val entry=data.getJSONObject(key)
            val body=entry.getString("payload")
            require(digest(body.toByteArray(Charsets.UTF_8))==entry.getString("sha256")){"Integrity check failed: "+group.label}
            group to JSONObject(body)
        }
    }
}
