package com.nexus.audio.ui

import android.os.SystemClock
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.nexus.audio.dsp.AudiophileRuntime
import com.nexus.audio.library.*
import com.nexus.audio.playback.*
import com.nexus.audio.studio.*
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay

@Composable fun StudioScreen(collection:LibraryState,model:StudioViewModel,playback:PlaybackViewModel,back:()->Unit){
    val audio by playback.state.collectAsState()
    val state by model.state.collectAsState()
    val live by StudioRuntime.live.collectAsState()
    val monitor by StudioRuntime.monitor.collectAsState()
    val loop by StudioRuntime.loop.collectAsState()
    val quality by AudiophileRuntime.settings.collectAsState()
    val path by AudiophileRuntime.path.collectAsState()
    val tracks=remember(collection.tracks,collection.hidden,collection.authorized){if(collection.authorized)collection.tracks.filterNot{it.uri in collection.hidden} else emptyList()}
    var a by rememberSaveable{mutableStateOf<String?>(null)}
    var b by rememberSaveable{mutableStateOf<String?>(null)}
    var choose by remember{mutableStateOf(0)}
    var query by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var start by remember{mutableStateOf<Long?>(null)}
    var end by remember{mutableStateOf<Long?>(null)}
    var note by remember{mutableStateOf("")}
    var delete by remember{mutableStateOf<String?>(null)}
    var speed by remember{mutableFloatStateOf(1f)}
    var pitch by remember{mutableFloatStateOf(0f)}
    var now by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
    val currentId=audio.queue.getOrNull(audio.index)?.id
    val canTime=audio.connected && !quality.unprocessed && path.outputEncoding=="16-bit PCM"
    fun fmt(v:Double)=String.format(Locale.US,"%.2f",v)
    DisposableEffect(Unit){
        StudioRuntime.visible=true
        onDispose{StudioRuntime.leave();playback.studioParameters(1f,1f)}
    }
    LaunchedEffect(currentId){start=null;end=null;note=""}
    LaunchedEffect(canTime){if(!canTime){speed=1f;pitch=0f;playback.studioParameters(1f,1f)}}
    LaunchedEffect(Unit){while(true){now=SystemClock.elapsedRealtime();delay(250)}}
    BackHandler(onBack=back)
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){it?.let(model::export)}
    val ta=tracks.firstOrNull{it.uri==a};val tb=tracks.firstOrNull{it.uri==b}
    val prepared=ta!=null && tb!=null && a!=b && audio.queue.any{it.uri==a} && audio.queue.any{it.uri==b}
    ScreenColumn{
        TextButton(onClick=back){Text("‹ Audio Lab")}
        PageHeader("REFERENCE LISTENING","Producer Studio","Local analysis, mix comparison and temporary monitoring.")
        NexusPanel{
            Text(audio.title.ifBlank{"No track selected"},style=MaterialTheme.typography.titleMedium)
            Text(formatPlaybackTime(audio.positionMs)+" / "+formatPlaybackTime(audio.durationMs),color=Muted)
            Slider(value=if(audio.durationMs>0)(audio.positionMs.toDouble()/audio.durationMs).toFloat().coerceIn(0f,1f) else 0f,
                onValueChange={playback.seek((it*audio.durationMs).toLong())},enabled=audio.seekable,modifier=Modifier.semantics{contentDescription="Studio playback position"})
            Button(onClick=playback::togglePlay,enabled=audio.hasTrack){Text(if(audio.playRequested)"Pause" else "Play")}
        }
        SectionTitle("Reference comparison")
        NexusPanel{
            OutlinedButton(onClick={choose=1;query=""}){Text("A · "+(ta?.title ?: "Choose mix"))}
            OutlinedButton(onClick={choose=2;query=""}){Text("B · "+(tb?.title ?: "Choose reference"))}
            Button(onClick={confirm=true},enabled=ta!=null && tb!=null && a!=b){Text("Load A/B queue")}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(onClick={ta?.let{playback.compareAt(it.uri,audio.positionMs,(it.durationMs-100).coerceAtLeast(0))}},enabled=prepared){Text("Listen A")}
                Button(onClick={tb?.let{playback.compareAt(it.uri,audio.positionMs,(it.durationMs-100).coerceAtLeast(0))}},enabled=prepared){Text("Listen B")}
            }
            Text("Switch at the same elapsed time. Loading replaces the queue; no automatic level matching or sample-accurate switching.",color=Muted)
        }
        SectionTitle("Source measurements")
        NexusPanel{
            Button(onClick={audio.currentUri?.let{model.analyze(it,audio.title)}},enabled=audio.currentUri!=null && !state.busy){Text("Analyze current track")}
            if(state.busy){LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick=model::cancel){Text("Cancel")}}
            state.message?.let{Text(it,color=Muted)}
            state.report?.let{r->
                Text(state.reportTitle+" · "+fmt(r.seconds)+" seconds",style=MaterialTheme.typography.titleMedium)
                Text("${r.rate} Hz · ${r.channels} ch",color=Muted)
                Canvas(Modifier.fillMaxWidth().height(100.dp)){
                    drawLine(Line,Offset(0f,size.height/2),Offset(size.width,size.height/2))
                    val step=size.width/r.waveform.size.coerceAtLeast(1)
                    r.waveform.forEachIndexed{i,v->val h=v.coerceIn(0f,1f)*size.height*.48f;val x=(i+.5f)*step;drawLine(Violet,Offset(x,size.height/2-h),Offset(x,size.height/2+h),strokeWidth=step.coerceAtLeast(1f))}
                }
                Text("Waveform: peak envelope, 0.5 s bins",color=Muted)
                Text("RMS: "+fmt(r.rms)+" dBFS")
                Text("Sample peak: "+fmt(r.peak)+" dBFS")
                Text("True-peak estimate: "+fmt(r.truePeakEstimate)+" dBTP")
                Text("Gated loudness estimate: "+(r.loudnessEstimate?.let{fmt(it)+" LUFS"} ?: "Unavailable"))
                Text("Stereo correlation: "+(r.correlation?.let(::fmt) ?: "Unavailable"))
                Text("Mono fold-down level change: "+(r.monoLossDb?.let{fmt(it)+" dB"} ?: "Unavailable"))
                OutlinedButton(onClick={export.launch("nexus-studio-report.json")},enabled=!state.busy){Text("Export JSON report")}
            }
            Text("First 120 seconds maximum. Approximate K-weighting and gated loudness, cubic-interpolated true peak; not certified BS.1770 measurements.",color=Muted)
        }
        SectionTitle("Live stereo scope")
        NexusPanel{
            val fresh=audio.playing && live.timestamp>0 && now-live.timestamp<1500
            Text(if(fresh)"RMS "+fmt(live.rms)+" dBFS · Correlation "+(live.correlation?.let(::fmt) ?: "Unavailable") else "Play supported PCM to activate meters")
            Canvas(Modifier.fillMaxWidth().height(160.dp)){
                val center=Offset(size.width/2,size.height/2);val scale=min(size.width,size.height)*.45f
                drawLine(Line,Offset(center.x,0f),Offset(center.x,size.height))
                drawLine(Line,Offset(0f,center.y),Offset(size.width,center.y))
                if(fresh)live.points.forEach{p->drawCircle(Violet,1.8f,Offset(center.x+(p.left-p.right).coerceIn(-2f,2f)*scale*.5f,center.y-(p.left+p.right).coerceIn(-2f,2f)*scale*.5f))}
            }
            Text("Vertical = mid · horizontal = side. Measures buffered PCM before studio monitor and output quantization.",color=Muted)
        }
        SectionTitle("Monitoring")
        NexusPanel{
            if(quality.unprocessed)Text("Monitoring bypassed by unprocessed mode.",color=Muted)
            if(path.inputChannels>2)Text("Studio monitoring bypassed for multichannel PCM.",color=Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                MonitorMode.entries.forEach{m->FilterChip(selected=monitor.mode==m,onClick={StudioRuntime.setMonitor(monitor.copy(mode=m))},label={Text(m.label)},enabled=!quality.unprocessed && path.inputChannels<=2)}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Isolation.entries.forEach{i->FilterChip(selected=monitor.isolation==i,onClick={StudioRuntime.setMonitor(monitor.copy(isolation=i))},label={Text(i.label)},enabled=!quality.unprocessed)}
            }
            Text("Side monitoring reproduces opposite-polarity side channels; stereo modes require stereo PCM. Effects stop when leaving Studio.",color=Muted)
        }
        SectionTitle("Loop and transport")
        NexusPanel{
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={StudioRuntime.setLoop(null);start=audio.positionMs},enabled=audio.seekable){Text("Set A")}
                OutlinedButton(onClick={StudioRuntime.setLoop(null);end=audio.positionMs},enabled=audio.seekable){Text("Set B")}
            }
            Text("A: "+(start?.let(::formatPlaybackTime) ?: "—")+" · B: "+(end?.let(::formatPlaybackTime) ?: "—"))
            val x=start;val y=end
            Button(onClick={if(currentId!=null && x!=null && y!=null)StudioRuntime.setLoop(LoopRegion(currentId,x,y))},
                enabled=audio.seekable && currentId!=null && x!=null && y!=null && y-x>=500 && y<=audio.durationMs-300){Text("Enable loop")}
            TextButton(onClick={StudioRuntime.setLoop(null);start=null;end=null},enabled=loop!=null || start!=null || end!=null){Text("Clear loop")}
            Text(if(loop!=null)"Loop active · approximate seek-based timing" else "Loop requires at least 500 ms and B at least 300 ms before track end.",color=Muted)
            Text("Speed: "+fmt(speed.toDouble())+"×")
            Slider(value=speed,onValueChange={speed=it},onValueChangeFinished={playback.studioParameters(speed,2f.pow(pitch/12))},valueRange=.5f..2f,enabled=canTime,modifier=Modifier.semantics{contentDescription="Playback speed"})
            Text("Pitch: "+fmt(pitch.toDouble())+" semitones")
            Slider(value=pitch,onValueChange={pitch=it},onValueChangeFinished={playback.studioParameters(speed,2f.pow(pitch/12))},valueRange=-12f..12f,enabled=canTime,modifier=Modifier.semantics{contentDescription="Pitch semitones"})
            TextButton(onClick={speed=1f;pitch=0f;playback.studioParameters(1f,1f)}){Text("Reset speed and pitch")}
            Text("Requested Media3 speed/pitch; available only on observed PCM16 path outside unprocessed mode. Resets when leaving Studio.",color=Muted)
        }
        SectionTitle("Production notes")
        NexusPanel{
            OutlinedTextField(value=note,onValueChange={note=it.take(1000)},label={Text("Note at current timestamp")},modifier=Modifier.fillMaxWidth())
            Button(onClick={audio.currentUri?.let{model.addNote(it,audio.positionMs,note);note=""}},enabled=audio.currentUri!=null && note.isNotBlank()){Text("Save timestamped note")}
            state.notes.filter{it.uri==audio.currentUri}.sortedBy{it.position}.forEach{n->
                HorizontalDivider(color=Line);Text(n.text)
                Row{TextButton(onClick={playback.seek(n.position)},enabled=audio.seekable){Text(formatPlaybackTime(n.position))}
                    TextButton(onClick={delete=n.id}){Text("Delete")}}
            }
        }
    }
    if(choose!=0)AlertDialog(onDismissRequest={choose=0},title={Text(if(choose==1)"Choose mix A" else "Choose reference B")},text={
        Column{
            OutlinedTextField(value=query,onValueChange={query=it},label={Text("Search library")})
            if(tracks.isEmpty())Text("Grant library audio permission and index music first.")
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=320.dp)){
                val filtered=tracks.filter{it.title.contains(query,true)||it.artist.contains(query,true)}
                items(filtered.size){i->val t=filtered[i];TextButton(onClick={if(choose==1)a=t.uri else b=t.uri;choose=0}){Text(t.title+" · "+t.artist)}}
            }
        }
    },confirmButton={TextButton(onClick={choose=0}){Text("Cancel")}})
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Replace playback queue?")},text={Text("The two reference tracks will become your current queue.")},
        confirmButton={TextButton(onClick={confirm=false;if(ta!=null && tb!=null)playback.playPlaylist(listOf(ta,tb),false)}){Text("Load")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
    delete?.let{id->AlertDialog(onDismissRequest={delete=null},title={Text("Delete note?")},confirmButton={TextButton(onClick={model.deleteNote(id);delete=null}){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})}
}
