package com.nexus.audio.analytics

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.*

data class ListeningTrack(val itemId:String,val uri:String,val title:String,val artist:String,val album:String,val durationMs:Long)
data class ListeningSlice(val session:String,val track:ListeningTrack,val day:String,val hour:Int,
    val started:Long,val ended:Long,val millis:Long,val plays:Int=0,val skips:Int=0)
enum class Transition { NONE, MANUAL, AUTOMATIC }
internal fun playThreshold(duration:Long):Long=if(duration>0)min(30000L,max(1L,duration/2)) else 30000L

/** Uses previous isPlaying state and monotonic clock; seeks and speed do not inflate time. */
internal class ListeningClock(private val newId:()->String={UUID.randomUUID().toString()}){
    private var track:ListeningTrack?=null
    private var session=""
    private var playing=false
    private var lastElapsed:Long?=null
    private var lastWall=0L
    private var listened=0L
    private var counted=false
    fun reset(){track=null;session="";playing=false;lastElapsed=null;listened=0;counted=false}
    fun observe(next:ListeningTrack?,isPlaying:Boolean,elapsed:Long,wall:Long,zone:ZoneId,
        transition:Transition=Transition.NONE):List<ListeningSlice>{
        val result=mutableListOf<ListeningSlice>()
        val old=track
        val previous=lastElapsed
        if(old!=null && playing && previous!=null){
            // Long scheduling gaps are not assumed to be uninterrupted playback.
            val delta=(elapsed-previous).coerceIn(0L,15000L)
            var cursor=lastWall
            val finish=cursor+delta
            while(cursor<finish){
                val local=Instant.ofEpochMilli(cursor).atZone(zone)
                val boundary=local.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val end=min(finish,max(cursor+1,boundary))
                val span=end-cursor
                listened+=span
                val play=if(!counted && listened>=playThreshold(old.durationMs)){counted=true;1}else 0
                result.add(ListeningSlice(session,old,local.toLocalDate().toString(),local.hour,cursor,end,span,play))
                cursor=end
            }
        }
        val changed=old?.itemId!=next?.itemId || transition!=Transition.NONE
        if(changed){
            if(old!=null && transition==Transition.MANUAL && listened>0 && !counted){
                val local=Instant.ofEpochMilli(wall).atZone(zone)
                result.add(ListeningSlice(session,old,local.toLocalDate().toString(),local.hour,wall,wall,0,skips=1))
            }
            session=if(next!=null)newId() else "";listened=0;counted=false
        }
        track=next;playing=isPlaying && next!=null;lastElapsed=elapsed;lastWall=wall
        return result
    }
}
enum class ListeningPeriod(val label:String){TODAY("Today"),WEEK("7 days"),MONTH("30 days"),YEAR("This year"),ALL("All time");
    fun start(today:LocalDate):LocalDate?=when(this){TODAY->today;WEEK->today.minusDays(6);MONTH->today.minusDays(29);YEAR->today.withDayOfYear(1);ALL->null}
}
data class Ranking(val name:String,val millis:Long,val plays:Long)
data class DayTotal(val day:String,val millis:Long,val plays:Long)
data class HistoryEntry(val title:String,val artist:String,val album:String,val started:Long,val ended:Long,val millis:Long,val plays:Long,val skips:Long)
data class ListeningSummary(val millis:Long=0,val plays:Long=0,val skips:Long=0,val tracks:Long=0,val artists:Long=0,
    val albums:Long=0,val discoveries:Long=0,val streak:Int=0,val bestStreak:Int=0,
    val topTracks:List<Ranking> = emptyList(),val topArtists:List<Ranking> = emptyList(),val topAlbums:List<Ranking> = emptyList(),
    val days:List<DayTotal> = emptyList(),val heat:List<Long> = List(168){0L},val history:List<HistoryEntry> = emptyList())
internal fun streaks(days:List<LocalDate>,today:LocalDate):Pair<Int,Int>{
    val ordered=days.distinct().filter{it<=today}.sorted()
    var best=0;var run=0;var prev:LocalDate?=null
    for(d in ordered){run=if(prev?.plusDays(1)==d)run+1 else 1;best=max(best,run);prev=d}
    return (if(prev==today || prev==today.minusDays(1))run else 0) to best
}
/** CSV cells are quoted; formula-looking metadata is escaped for spreadsheet safety. */
internal fun csvCell(value:String):String {
    val safe=if(value.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r'))"'"+value else value
    return "\""+safe.replace("\"","\"\"")+"\""
}
