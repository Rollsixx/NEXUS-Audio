package com.nexus.audio.intelligence

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal class AnalysisStore(context:Context):SQLiteOpenHelper(context,"nexus_analysis.db",null,1){
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE features(uri TEXT PRIMARY KEY, modified INTEGER NOT NULL, bytes INTEGER NOT NULL, seconds REAL NOT NULL, bpm REAL, tempo_conf REAL, musical_key TEXT, key_conf REAL, rms REAL, peak REAL, crest REAL, energy REAL, bass REAL, mid REAL, treble REAL, clipped INTEGER)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){db.execSQL("DROP TABLE IF EXISTS features");onCreate(db)}
    fun read():Map<String,MusicAnalysis> = readableDatabase.rawQuery("SELECT uri,modified,bytes,seconds,bpm,tempo_conf,musical_key,key_conf,rms,peak,crest,energy,bass,mid,treble,clipped FROM features",null).use{c->
        buildMap{while(c.moveToNext()){
            val a=MusicAnalysis(c.getString(0),c.getLong(1),c.getLong(2),c.getDouble(3),if(c.isNull(4))null else c.getDouble(4),
                c.getDouble(5),c.getString(6),c.getDouble(7),c.getDouble(8),c.getDouble(9),c.getDouble(10),c.getDouble(11),
                c.getDouble(12),c.getDouble(13),c.getDouble(14),c.getLong(15))
            put(a.uri,a)
        }}
    }
    fun put(a:MusicAnalysis){
        writableDatabase.insertWithOnConflict("features",null,ContentValues().apply{
            put("uri",a.uri);put("modified",a.modified);put("bytes",a.size);put("seconds",a.seconds)
            put("bpm",a.bpm);put("tempo_conf",a.tempoConfidence);put("musical_key",a.key);put("key_conf",a.keyConfidence)
            put("rms",a.rmsDb);put("peak",a.peakDb);put("crest",a.crestDb);put("energy",a.energy)
            put("bass",a.bass);put("mid",a.mid);put("treble",a.treble);put("clipped",a.clipped)
        },SQLiteDatabase.CONFLICT_REPLACE).also{check(it!=-1L){"Unable to save analysis"}}
    }
    fun clear(){writableDatabase.delete("features",null,null)}
}
