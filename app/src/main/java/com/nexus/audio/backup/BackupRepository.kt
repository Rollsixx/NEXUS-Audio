package com.nexus.audio.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.util.AtomicFile
import com.nexus.audio.analytics.ListeningStore
import com.nexus.audio.intelligence.AnalysisStore
import com.nexus.audio.playlist.PlaylistStore
import com.nexus.audio.dsp.EqJson
import com.nexus.audio.dsp.HeadphoneJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.time.LocalDate

internal class BackupRepository(private val context:Context){
    private val lyricDir=File(context.filesDir,"lyrics")
    private val lyricName=Regex("[a-f0-9]{64}\\.json")
    private val lyricKey=Regex("[a-f0-9]{64}")
    private val specs=mapOf(
        "nexus_ui" to mapOf("show_mini" to "b","motion" to "b","restore_queue" to "b"),
        "nexus_library" to mapOf("hidden" to "set"),
        "nexus_playback_session" to mapOf("queue" to "s","index" to "i","position" to "l","shuffle" to "b","repeat" to "i"),
        "nexus_dsp" to (listOf("enabled","headroom","mono","compressor","limiter").associateWith{"b"}+
            listOf("preamp","bass","width","balance","threshold","ratio","attack","release","ceiling").associateWith{"f"}+mapOf("eq" to "s")),
        "nexus_audiophile" to mapOf("unprocessed" to "b","replay" to "s","preamp" to "f","prevent_clipping" to "b","dither" to "b"),
        "nexus_eq_presets" to mapOf("presets" to "s"),
        "nexus_headphones" to mapOf("profiles" to "s","bindings" to "s","selected" to "s","enabled" to "b","automatic" to "b","headroom" to "b"),
        "nexus_listening_privacy" to mapOf("enabled" to "b"),
        "nexus_studio_notes" to mapOf("notes" to "s"),
        "nexus_lyrics" to emptyMap()
    )
    private fun prefsFor(g:BackupGroup)=when(g){
        BackupGroup.SETTINGS->listOf("nexus_ui","nexus_library","nexus_playback_session")
        BackupGroup.LYRICS->listOf("nexus_lyrics")
        BackupGroup.DSP->listOf("nexus_dsp","nexus_audiophile","nexus_eq_presets")
        BackupGroup.HEADPHONES->listOf("nexus_headphones")
        BackupGroup.ANALYTICS->listOf("nexus_listening_privacy")
        BackupGroup.NOTES->listOf("nexus_studio_notes")
        else->emptyList()
    }
    private fun type(name:String,key:String):String?=if(name=="nexus_lyrics" && lyricKey.matches(key))"l" else specs[name]?.get(key)
    private fun snapshotPrefs(name:String):JSONObject=JSONObject().apply{
        context.getSharedPreferences(name,0).all.forEach{(key,value)->
            val t=type(name,key)
            if(t!=null && value!=null)put(key,if(value is Set<*>)JSONArray(value.toList()) else value)
        }
    }
    private fun contentUri(s:String){require(s.length<=8192 && Uri.parse(s).scheme=="content" && !Uri.parse(s).authority.isNullOrBlank()){"Invalid local track reference"}}
    private fun validatePrefs(name:String,p:JSONObject){
        require(p.length()<=50000)
        for(k in p.keys()){
            val v=p.get(k)
            when(type(name,k)){
                "b"->require(v is Boolean)
                "s"->require(v is String && v.length<=MAX_BACKUP_BYTES)
                "i"->require(v is Int || v is Long && v in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
                "l"->require(v is Int || v is Long)
                "f"->require(v is Number && v.toFloat().isFinite())
                "set"->{require(v is JSONArray && v.length()<=50000);for(i in 0 until v.length())contentUri(v.getString(i))}
                else->error("Unsupported preference: $name/$k")
            }
            if(name=="nexus_lyrics")require(p.getLong(k) in -30000..30000)
        }
        when(name){
            "nexus_playback_session"->{
                require(p.optInt("index",0)>=0 && p.optLong("position",0)>=0 && p.optInt("repeat",0) in 0..2)
                if(p.has("queue")){val a=JSONArray(p.getString("queue"));require(a.length()<=50000)
                    for(i in 0 until a.length()){val row=a.getJSONObject(i);contentUri(row.getString("uri"));require(row.getString("id").isNotBlank())}}
            }
            "nexus_dsp"->if(p.has("eq")){EqJson.decode(JSONObject(p.getString("eq")))}
            "nexus_audiophile"->if(p.has("replay"))require(p.getString("replay") in listOf("OFF","TRACK","ALBUM"))
            "nexus_eq_presets"->if(p.has("presets")){val a=JSONArray(p.getString("presets"));require(a.length()<=100)
                for(i in 0 until a.length()){val v=a.getJSONObject(i);require(v.getString("name").length<=80);v.getString("id");EqJson.decode(v.getJSONObject("eq"))}}
            "nexus_headphones"->{
                if(p.has("profiles")){val a=JSONArray(p.getString("profiles"));require(a.length()<=50)
                    for(i in 0 until a.length())HeadphoneJson.decode(a.getJSONObject(i))}
                if(p.has("bindings")){val v=JSONObject(p.getString("bindings"));require(v.length()<=1000);for(k in v.keys())v.getString(k)}
            }
            "nexus_studio_notes"->if(p.has("notes")){val a=JSONArray(p.getString("notes"));require(a.length()<=2000)
                for(i in 0 until a.length()){val n=a.getJSONObject(i);contentUri(n.getString("uri"));require(n.getLong("positionMs")>=0 && n.getString("text").length<=1000);n.getString("id")}}
        }
    }
    private fun applyPrefs(name:String,p:JSONObject){
        val e=context.getSharedPreferences(name,0).edit().clear()
        for(k in p.keys())when(type(name,k)){
            "b"->e.putBoolean(k,p.getBoolean(k));"s"->e.putString(k,p.getString(k))
            "i"->e.putInt(k,p.getInt(k));"l"->e.putLong(k,p.getLong(k));"f"->e.putFloat(k,p.getDouble(k).toFloat())
            "set"->{val a=p.getJSONArray(k);e.putStringSet(k,(0 until a.length()).map{a.getString(it)}.toSet())}
        }
        check(e.commit()){"Preferences could not be saved"}
    }
    private data class Table(val name:String,val columns:List<String>,val kinds:String)
    private fun tables(g:BackupGroup):List<Table> = when(g){
        BackupGroup.PLAYLISTS->listOf(Table("playlists",listOf("id","name","updated"),"ssl"),Table("entries",listOf("playlist_id","uri","position"),"ssl"))
        BackupGroup.ANALYTICS->listOf(Table("slices",listOf("session","uri","title","artist","album","day","hour","started","ended","millis","plays","skips"),"ssssssllllll"))
        BackupGroup.ANALYSIS->listOf(Table("features",listOf("uri","modified","bytes","seconds","bpm","tempo_conf","musical_key","key_conf","rms","peak","crest","energy","bass","mid","treble","clipped"),"slldddSddddddddl"))
        else->emptyList()
    }
    private fun helper(g:BackupGroup):SQLiteOpenHelper=when(g){
        BackupGroup.PLAYLISTS->PlaylistStore(context)
        BackupGroup.ANALYTICS->ListeningStore(context)
        BackupGroup.ANALYSIS->AnalysisStore(context)
        else->error("Not a database category")
    }
    private fun snapshotTables(g:BackupGroup):JSONObject {
        val result=JSONObject()
        if(tables(g).isEmpty())return result
        helper(g).use{h->
            val db=h.readableDatabase
            db.beginTransactionNonExclusive()
            try{
                for(t in tables(g)){
                    val rows=JSONArray()
                    db.query(t.name,t.columns.toTypedArray(),null,null,null,null,null).use{c->
                        while(c.moveToNext()){
                            require(rows.length()<100000){"Too many rows in "+t.name}
                            val row=JSONArray()
                            for(i in t.columns.indices)row.put(when(c.getType(i)){
                                Cursor.FIELD_TYPE_NULL->JSONObject.NULL
                                Cursor.FIELD_TYPE_INTEGER->c.getLong(i)
                                Cursor.FIELD_TYPE_FLOAT->c.getDouble(i)
                                Cursor.FIELD_TYPE_STRING->c.getString(i)
                                else->error("Unsupported database value")
                            })
                            rows.put(row)
                        }
                    }
                    result.put(t.name,rows)
                }
                db.setTransactionSuccessful()
            }finally{db.endTransaction()}
        }
        return result
    }
    private fun validateTables(g:BackupGroup,data:JSONObject){
        require(data.keys().asSequence().toSet()==tables(g).map{it.name}.toSet())
        for(t in tables(g)){
            val a=data.getJSONArray(t.name);require(a.length()<=100000)
            for(i in 0 until a.length()){
                val row=a.getJSONArray(i);require(row.length()==t.columns.size)
                for(j in t.columns.indices){
                    val v=row.get(j);val kind=t.kinds[j]
                    // Analysis tempo, key and selected measurements may be null.
                    if(v==JSONObject.NULL){require(t.name=="features" && j in listOf(4,6));continue}
                    when(kind.lowercaseChar()){
                        's'->require(v is String && v.length<=8192)
                        'l'->require(v is Int || v is Long)
                        'd'->require(v is Number && v.toDouble().isFinite())
                    }
                    if(t.columns[j]=="uri")contentUri(row.getString(j))
                }
                if(t.name=="slices"){
                    LocalDate.parse(row.getString(5));require(row.getInt(6) in 0..23 && row.getLong(8)>=row.getLong(7) && row.getLong(9)>=0 && row.getLong(10) in 0..1 && row.getLong(11) in 0..1)
                }
                if(t.name=="entries")require(row.getLong(2)>=0)
                if(t.name=="features")require(row.getLong(1)>=0 && row.getLong(2)>=0 && row.getDouble(3)>0 && row.getLong(15)>=0)
            }
        }
    }
    private fun applyTables(g:BackupGroup,data:JSONObject){
        if(tables(g).isEmpty())return
        helper(g).use{h->
            val db=h.writableDatabase
            db.beginTransaction()
            try{
                for(t in tables(g).reversed())db.delete(t.name,null,null)
                for(t in tables(g)){
                    val a=data.getJSONArray(t.name)
                    for(i in 0 until a.length()){
                        val row=a.getJSONArray(i);val v=ContentValues()
                        for(j in t.columns.indices){
                            val key=t.columns[j]
                            if(row.isNull(j))v.putNull(key)
                            else when(t.kinds[j].lowercaseChar()){
                                's'->v.put(key,row.getString(j));'l'->v.put(key,row.getLong(j));'d'->v.put(key,row.getDouble(j))
                            }
                        }
                        db.insertOrThrow(t.name,null,v)
                    }
                }
                if(g==BackupGroup.PLAYLISTS)db.execSQL("INSERT OR IGNORE INTO playlists VALUES ('favorites','Favorites',0)")
                db.setTransactionSuccessful()
            }finally{db.endTransaction()}
        }
    }
    private fun snapshotLyrics():JSONObject=JSONObject().apply{
        for(f in lyricDir.listFiles().orEmpty().filter{it.isFile && lyricName.matches(it.name)}){
            require(length()<50000)
            val bytes=AtomicFile(f).openRead().use{readBounded(it,6*1024*1024)}
            put(f.name,JSONObject(bytes.toString(Charsets.UTF_8)))
        }
    }
    private fun validateLyrics(data:JSONObject){
        require(data.length()<=50000)
        for(k in data.keys()){
            require(lyricName.matches(k)){"Invalid lyric filename"}
            val j=data.getJSONObject(k)
            require(j.getString("text").length<=1024*1024 && j.getString("source").length<=8192)
        }
    }
    private fun applyLyrics(data:JSONObject){
        check(lyricDir.exists() || lyricDir.mkdirs())
        lyricDir.listFiles().orEmpty().filter{lyricName.matches(it.name)}.forEach{AtomicFile(it).delete()}
        for(k in data.keys())atomicWrite(File(lyricDir,k),data.getJSONObject(k).toString().toByteArray(Charsets.UTF_8))
    }
    fun snapshot(groups:Set<BackupGroup>):Map<BackupGroup,JSONObject> = groups.associateWith{g->
        val prefs=JSONObject()
        prefsFor(g).forEach{prefs.put(it,snapshotPrefs(it))}
        JSONObject().put("prefs",prefs).put("tables",snapshotTables(g)).put("lyrics",if(g==BackupGroup.LYRICS)snapshotLyrics() else JSONObject())
    }
    fun empty(groups:Set<BackupGroup>):Map<BackupGroup,JSONObject> = groups.associateWith{g->
        val prefs=JSONObject();prefsFor(g).forEach{prefs.put(it,JSONObject())}
        val rows=JSONObject();tables(g).forEach{rows.put(it.name,JSONArray())}
        JSONObject().put("prefs",prefs).put("tables",rows).put("lyrics",JSONObject())
    }
    fun validate(groups:Map<BackupGroup,JSONObject>){
        require(groups.isNotEmpty())
        for((g,data) in groups){
            val p=data.getJSONObject("prefs")
            require(p.keys().asSequence().toSet()==prefsFor(g).toSet())
            for(name in prefsFor(g))validatePrefs(name,p.getJSONObject(name))
            validateTables(g,data.getJSONObject("tables"))
            val lyrics=data.getJSONObject("lyrics")
            if(g==BackupGroup.LYRICS)validateLyrics(lyrics) else require(lyrics.length()==0)
        }
    }
    fun apply(groups:Map<BackupGroup,JSONObject>){
        validate(groups)
        for((g,data) in groups){
            applyTables(g,data.getJSONObject("tables"))
            if(g==BackupGroup.LYRICS)applyLyrics(data.getJSONObject("lyrics"))
            val p=data.getJSONObject("prefs")
            for(name in prefsFor(g))applyPrefs(name,p.getJSONObject(name))
        }
    }
    fun read(uri:Uri):Map<BackupGroup,JSONObject> =
        requireNotNull(context.contentResolver.openInputStream(uri)).use{BackupFormat.decode(readBounded(it,MAX_BACKUP_BYTES))}.also(::validate)
    fun export(uri:Uri,groups:Set<BackupGroup>){
        val data=snapshot(groups)
        validate(data)
        val bytes=BackupFormat.encode(data)
        requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}
    }
}
internal fun readBounded(input:InputStream,limit:Int):ByteArray{
    val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
    while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=limit){"File exceeds size limit"};out.write(buffer,0,n)}
    return out.toByteArray()
}
internal fun atomicWrite(file:File,bytes:ByteArray){
    val target=AtomicFile(file);val out=target.startWrite()
    try{out.write(bytes);target.finishWrite(out)}catch(e:Exception){target.failWrite(out);throw e}
}
