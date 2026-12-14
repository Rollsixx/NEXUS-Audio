package com.nexus.audio.analytics

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import org.json.JSONObject
import java.time.LocalDate

internal class ListeningStore(private val context:Context):SQLiteOpenHelper(context,"nexus_listening.db",null,2){
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE slices(session TEXT NOT NULL, uri TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, day TEXT NOT NULL, hour INTEGER NOT NULL, started INTEGER NOT NULL, ended INTEGER NOT NULL, millis INTEGER NOT NULL, plays INTEGER NOT NULL, skips INTEGER NOT NULL, PRIMARY KEY(session,day,hour))")
        db.execSQL("CREATE INDEX slices_day ON slices(day)")
        db.execSQL("CREATE INDEX slices_uri ON slices(uri,day)")
        createIndexes(db)
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){if(oldVersion<2)createIndexes(db)}
    private fun createIndexes(db:SQLiteDatabase){
        db.execSQL("CREATE INDEX IF NOT EXISTS slices_day_hour ON slices(day,hour)")
        db.execSQL("CREATE INDEX IF NOT EXISTS slices_started ON slices(started,session)")
    }
    fun record(slices:List<ListeningSlice>){
        if(slices.isEmpty())return
        val db=writableDatabase
        db.beginTransaction()
        try{
            for(s in slices){
                val inserted=db.insertWithOnConflict("slices",null,ContentValues().apply{
                    put("session",s.session);put("uri",s.track.uri);put("title",s.track.title);put("artist",s.track.artist);put("album",s.track.album)
                    put("day",s.day);put("hour",s.hour);put("started",s.started);put("ended",s.ended);put("millis",s.millis);put("plays",s.plays);put("skips",s.skips)
                },SQLiteDatabase.CONFLICT_IGNORE)
                if(inserted==-1L)db.execSQL("UPDATE slices SET title=?,artist=?,album=?,started=min(started,?),ended=max(ended,?),millis=millis+?,plays=plays+?,skips=skips+? WHERE session=? AND day=? AND hour=?",
                    arrayOf<Any>(s.track.title,s.track.artist,s.track.album,s.started,s.ended,s.millis,s.plays,s.skips,s.session,s.day,s.hour))
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    fun clear(){
        writableDatabase.rawQuery("PRAGMA secure_delete=ON",null).use{it.moveToFirst()}
        writableDatabase.delete("slices",null,null)
    }
    fun summary(period:ListeningPeriod,today:LocalDate):ListeningSummary{
        val db=readableDatabase
        val start=period.start(today)?.toString()
        val args=if(start==null)arrayOf(today.toString()) else arrayOf(start,today.toString())
        val where=if(start==null)"day<=?" else "day>=? AND day<=?"
        val totals=db.rawQuery("SELECT coalesce(sum(millis),0),coalesce(sum(plays),0),coalesce(sum(skips),0),count(DISTINCT CASE WHEN millis>0 THEN uri END),count(DISTINCT CASE WHEN millis>0 AND artist<>'' THEN artist END),count(DISTINCT CASE WHEN millis>0 AND album<>'' THEN artist||char(31)||album END) FROM slices WHERE $where",args).use{c->c.moveToFirst();List(6){c.getLong(it)}}
        fun ranking(group:String,label:String):List<Ranking> =
            db.rawQuery("SELECT $label,sum(millis),sum(plays) FROM slices WHERE $where AND millis>0 GROUP BY $group ORDER BY sum(millis) DESC,sum(plays) DESC LIMIT 10",args).use{c->
                buildList{while(c.moveToNext())add(Ranking(c.getString(0),c.getLong(1),c.getLong(2)))}
            }
        val discoveries=db.rawQuery("SELECT count(*) FROM (SELECT min(day) AS day FROM slices WHERE millis>0 GROUP BY uri) WHERE $where",args).use{it.moveToFirst();it.getLong(0)}
        val days=db.rawQuery("SELECT day,sum(millis),sum(plays) FROM slices WHERE $where GROUP BY day ORDER BY day DESC LIMIT 366",args).use{c->
            buildList{while(c.moveToNext())add(DayTotal(c.getString(0),c.getLong(1),c.getLong(2)))}.reversed()
        }
        val activeDays=db.rawQuery("SELECT DISTINCT day FROM slices WHERE millis>0 AND day<=? ORDER BY day",arrayOf(today.toString())).use{c->
            buildList{while(c.moveToNext())add(LocalDate.parse(c.getString(0)))}
        }
        val streak=streaks(activeDays,today)
        val heat=LongArray(168)
        db.rawQuery("SELECT day,hour,sum(millis) FROM slices WHERE $where GROUP BY day,hour",args).use{c->
            while(c.moveToNext()){val weekday=LocalDate.parse(c.getString(0)).dayOfWeek.value-1;heat[weekday*24+c.getInt(1)]+=c.getLong(2)}
        }
        val history=db.rawQuery("SELECT max(title),max(artist),max(album),min(started),max(ended),sum(millis),sum(plays),sum(skips) FROM slices WHERE $where GROUP BY session ORDER BY max(ended) DESC LIMIT 100",args).use{c->
            buildList{while(c.moveToNext())add(HistoryEntry(c.getString(0),c.getString(1),c.getString(2),c.getLong(3),c.getLong(4),c.getLong(5),c.getLong(6),c.getLong(7)))}
        }
        return ListeningSummary(totals[0],totals[1],totals[2],totals[3],totals[4],totals[5],discoveries,streak.first,streak.second,
            ranking("uri","max(title)"),ranking("artist","CASE WHEN artist='' THEN 'Unknown artist' ELSE artist END"),
            ranking("artist,album","CASE WHEN album='' THEN 'Unknown album' ELSE album END || CASE WHEN artist='' THEN '' ELSE ' · '||artist END"),
            days,heat.toList(),history)
    }
    fun export(uri:Uri,json:Boolean){
        requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use{out->
            val keys=listOf("session","title","artist","album","localDay","localHour","startedEpochMs","endedEpochMs","listenedMs","plays","skips")
            if(json)out.write("{\"version\":1,\"description\":\"Local hourly listening slices; no source URIs\",\"history\":[")
            else{out.write(keys.joinToString(","));out.newLine()}
            var first=true
            readableDatabase.rawQuery("SELECT session,title,artist,album,day,hour,started,ended,millis,plays,skips FROM slices ORDER BY started,session",null).use{c->
                while(c.moveToNext()){
                    if(json){
                        if(!first)out.write(",")
                        val row=JSONObject()
                        for(i in keys.indices)row.put(keys[i],if(i<5)c.getString(i) else c.getLong(i))
                        out.write(row.toString());first=false
                    }else{
                        out.write(keys.indices.joinToString(","){i->if(i<5)csvCell(c.getString(i)) else c.getLong(i).toString()});out.newLine()
                    }
                }
            }
            if(json)out.write("]}")
        }
    }
}
