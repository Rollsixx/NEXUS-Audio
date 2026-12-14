package com.nexus.audio.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nexus.audio.analytics.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun listeningDuration(ms:Long):String{
    val minutes=ms.coerceAtLeast(0)/60000
    val seconds=ms.coerceAtLeast(0)/1000%60
    return if(minutes>=60)"${minutes/60}h ${minutes%60}m" else if(minutes>0)"${minutes}m ${seconds}s" else "${seconds}s"
}
private fun listeningDate(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("MMM d, HH:mm",Locale.getDefault()))

@Composable fun ListeningScreen(back:()->Unit){
    val enabled by ListeningRuntime.enabled.collectAsState()
    val revision by ListeningRuntime.revision.collectAsState()
    val clearing by ListeningRuntime.clearing.collectAsState()
    val storageError by ListeningRuntime.error.collectAsState()
    var period by rememberSaveable{mutableStateOf(ListeningPeriod.MONTH)}
    var summary by remember(period){mutableStateOf<ListeningSummary?>(null)}
    var loading by remember{mutableStateOf(true)}
    var message by remember{mutableStateOf<String?>(null)}
    var confirmDelete by remember{mutableStateOf(false)}
    var exporting by remember{mutableStateOf(false)}
    var trend by rememberSaveable{mutableStateOf("Daily")}
    val scope=rememberCoroutineScope()
    fun export(uri:android.net.Uri,json:Boolean){
        if(exporting)return
        exporting=true;message=null
        scope.launch{
            try{ListeningRuntime.export(uri,json);message="History exported"}
            catch(e:CancellationException){throw e}
            catch(e:Exception){message=e.message ?: "Export failed"}
            finally{exporting=false}
        }
    }
    val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){it?.let{uri->export(uri,false)}}
    val json=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){it?.let{uri->export(uri,true)}}
    LaunchedEffect(period,revision){
        loading=true
        try{summary=ListeningRuntime.summary(period)}
        catch(e:CancellationException){throw e}
        catch(e:Exception){message=e.message ?: "Unable to read listening history"}
        finally{loading=false}
    }
    BackHandler(onBack=back)
    ScreenColumn{
        TextButton(onClick=back){Text("‹ Settings")}
        PageHeader("PRIVATE LISTENING INSIGHTS","Listening analytics","Your local playback history, entirely on this device.")
        NexusPanel{
            if(clearing){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Deleting history…",color=Muted)}
            else SettingRow("Record listening history","Optional. Records track metadata and listening times only when enabled.",enabled){ListeningRuntime.setEnabled(it)}
            Text(if(enabled)"Tracking enabled" else "Tracking off · existing history retained",color=Violet)
            Text("A play is counted after 30 seconds of active playback or half the duration of a shorter track. A skip is an early manual transition after some listening. Pauses, buffering and seeks do not add track duration.",color=Muted)
            if(storageError!=null)Text(storageError.orEmpty(),color=MaterialTheme.colorScheme.error)
            message?.let{Text(it,color=Violet)}
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            ListeningPeriod.entries.forEach{p->FilterChip(selected=p==period,onClick={period=p},label={Text(p.label)})}
        }
        if(loading && summary==null)LinearProgressIndicator(Modifier.fillMaxWidth())
        summary?.let{s->
            SectionTitle("Listening recap")
            NexusPanel{
                Text(listeningDuration(s.millis),style=MaterialTheme.typography.headlineMedium,color=Violet)
                Text("Active playback · "+period.label,color=Muted)
                Text("${s.plays} counted plays · ${s.skips} early skips")
                Text("${s.tracks} unique tracks · ${s.artists} named artists · ${s.albums} named albums")
                Text("${s.discoveries} tracks first heard since tracking began")
                Text("Current streak: ${s.streak} days · Best: ${s.bestStreak} days")
                Text("Streaks use all recorded history, with a day active after any positive listening time.",color=Muted)
                if(s.millis==0L)Text("No listening recorded in this period. Enable tracking and play local music.",color=Muted)
                else{
                    s.topTracks.firstOrNull()?.let{Text("Top track: "+it.name,color=Violet)}
                    s.topArtists.firstOrNull()?.let{Text("Top artist: "+it.name)}
                    s.topAlbums.firstOrNull()?.let{Text("Top album: "+it.name)}
                }
            }
            SectionTitle("Listening trends")
            NexusPanel{
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf("Daily","Weekly","Monthly").forEach{t->FilterChip(selected=trend==t,onClick={trend=t},label={Text(t)})}
                }
                val today=LocalDate.now()
                val totals=remember(s.days,trend,period,today){
                    val from=maxOf(period.start(today) ?: today.minusDays(365),today.minusDays(365))
                    val lookup=s.days.associate{LocalDate.parse(it.day) to it.millis}
                    val grouped=linkedMapOf<String,Long>()
                    var day=from
                    while(day<=today){
                        val key=when(trend){
                            "Weekly"->day.minusDays((day.dayOfWeek.value-1).toLong()).toString()
                            "Monthly"->day.toString().take(7)
                            else->day.toString()
                        }
                        grouped[key]=(grouped[key] ?: 0L)+(lookup[day] ?: 0L)
                        day=day.plusDays(1)
                    }
                    grouped.entries.toList().takeLast(if(trend=="Daily")14 else 12).map{it.key to it.value}
                }
                val peak=totals.maxOfOrNull{it.second}?.coerceAtLeast(1L) ?: 1L
                Canvas(Modifier.fillMaxWidth().height(96.dp).semantics{
                    contentDescription=totals.joinToString("; "){it.first+": "+listeningDuration(it.second)}
                }){
                    val step=size.width/totals.size.coerceAtLeast(1)
                    totals.forEachIndexed{i,t->
                        val h=(t.second.toDouble()/peak).toFloat()*size.height
                        drawRect(Violet,Offset(i*step+step*.15f,size.height-h),Size(step*.7f,h))
                    }
                }
                Text((totals.firstOrNull()?.first ?: "—")+" — "+(totals.lastOrNull()?.first ?: "—"),color=Muted)
                totals.takeLast(4).forEach{(date,ms)->Text("$date · "+listeningDuration(ms))}
                Text("Recent trend buckets inside the selected range. Partial weeks/months are included.",color=Muted)
            }
            SectionTitle("Listening heatmap")
            NexusPanel{
                val max=s.heat.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                val busiest=s.heat.indices.maxByOrNull{s.heat[it]} ?: 0
                val dayNames=listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun")
                Canvas(Modifier.fillMaxWidth().height(112.dp).semantics{
                    contentDescription=if(s.heat.sum()==0L)"No listening activity" else "Busiest hour: "+dayNames[busiest/24]+" "+(busiest%24)+":00"
                }){
                    val w=size.width/24;val h=size.height/7
                    for(d in 0..6)for(hour in 0..23){
                        val value=s.heat[d*24+hour]
                        val c=if(value==0L)Raised else Violet.copy(alpha=.2f+.8f*(value.toDouble()/max).toFloat())
                        drawRect(c,Offset(hour*w+1,d*h+1),Size((w-2).coerceAtLeast(1f),(h-2).coerceAtLeast(1f)))
                    }
                }
                Text("Rows Mon–Sun · columns 00:00–23:00",color=Muted)
                if(s.heat.sum()>0)Text("Busiest hour: "+dayNames[busiest/24]+" "+String.format(Locale.US,"%02d:00",busiest%24)+" · "+listeningDuration(s.heat[busiest]))
            }
            ListeningRanking("Top tracks",s.topTracks)
            ListeningRanking("Top artists",s.topArtists)
            ListeningRanking("Top albums",s.topAlbums)
            SectionTitle("Recent history")
            NexusPanel{
                if(s.history.isEmpty())Text("No sessions in this period.",color=Muted)
                s.history.take(20).forEach{h->
                    Text(h.title,style=MaterialTheme.typography.titleSmall)
                    Text(h.artist.ifBlank{"Unknown artist"}+" · "+listeningDate(h.started),color=Muted)
                    Text(listeningDuration(h.millis)+" · "+h.plays+" play(s) · "+h.skips+" skip(s)")
                    HorizontalDivider(color=Line)
                }
                Text("Latest 20 sessions shown. Export includes all saved slices.",color=Muted)
            }
        }
        SectionTitle("History and privacy")
        NexusPanel{
            Text("Exports include all recorded history, track titles, artist/album names and timestamps, but not local file URIs. Choose where to save the report.",color=Muted)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={csv.launch("nexus-listening-history.csv")},enabled=!exporting && !clearing){Text("Export CSV")}
                OutlinedButton(onClick={json.launch("nexus-listening-history.json")},enabled=!exporting){Text("Export JSON")}
            }
            if(exporting)LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedButton(onClick={confirmDelete=true},enabled=!exporting){Text("Disable and delete history")}
            Text("Deleting history does not delete music, playlists, notes or copies you exported.",color=Muted)
        }
    }
    if(confirmDelete)AlertDialog(onDismissRequest={confirmDelete=false},title={Text("Disable tracking and delete history?")},
        text={Text("All recorded listening history and discovery statistics will be removed. Tracking stays disabled until you enable it again.")},
        confirmButton={TextButton(onClick={confirmDelete=false;ListeningRuntime.setEnabled(false);ListeningRuntime.clear();message=null}){Text("Delete history")}},
        dismissButton={TextButton(onClick={confirmDelete=false}){Text("Cancel")}})
}
@Composable private fun ListeningRanking(title:String,items:List<Ranking>){
    SectionTitle(title)
    NexusPanel{
        if(items.isEmpty())Text("No results",color=Muted)
        items.forEachIndexed{i,t->
            Text("${i+1}. ${t.name}")
            LinearProgressIndicator(progress={(t.millis.toDouble()/(items.first().millis.coerceAtLeast(1))).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
            Text(listeningDuration(t.millis)+" · "+t.plays+" counted plays",color=Muted)
        }
        Text("Ranked by active listening time",color=Muted)
    }
}
