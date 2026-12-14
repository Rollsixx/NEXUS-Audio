package com.nexus.audio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexus.audio.intelligence.*
import com.nexus.audio.library.*
import com.nexus.audio.playback.PlaybackViewModel
import com.nexus.audio.playlist.PlaylistViewModel
import java.util.Locale

@Composable fun IntelligenceScreen(collection:LibraryState,model:IntelligenceViewModel,playback:PlaybackViewModel,playlists:PlaylistViewModel,back:()->Unit){
    val state by model.state.collectAsState()
    val audio by playback.state.collectAsState()
    val playlistState by playlists.state.collectAsState()
    val library=remember(collection.tracks,collection.hidden,collection.authorized){
        if(collection.authorized)collection.tracks.distinctBy{it.uri}.filterNot{it.uri in collection.hidden} else emptyList()
    }
    val valid=remember(library,state.features){library.mapNotNull{t->state.features[t.uri]?.takeIf{it.matches(t.modifiedSeconds,t.sizeBytes)}?.let{t.uri to it}}.toMap()}
    var mix by rememberSaveable{mutableStateOf(SmartMix.CALM)}
    var query by rememberSaveable{mutableStateOf("")}
    var detail by remember{mutableStateOf<String?>(null)}
    var clear by remember{mutableStateOf(false)}
    val smart=remember(library,valid,mix,audio.currentUri){smartTracks(library,valid,mix,audio.currentUri)}
    val shown=remember(library,query){library.filter{t->listOf(t.title,t.artist,t.album).any{it.contains(query,true)}}}
    fun decimal(v:Double)=String.format(Locale.US,"%.1f",v)
    BackHandler(onBack=back)
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{
            TextButton(onClick=back){Text("‹ Library")}
            PageHeader("OFFLINE ANALYSIS","Music intelligence","Discover music by estimated tempo, key and signal characteristics.")
        }
        item{
            NexusPanel{
                Text("${valid.size} / ${library.size} visible tracks analyzed",style=MaterialTheme.typography.titleMedium)
                if(!collection.authorized)Text("Grant library audio permission first.",color=Muted)
                if(state.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(state.running){
                    LinearProgressIndicator(progress={if(state.total>0)state.done.toFloat()/state.total else 0f},modifier=Modifier.fillMaxWidth())
                    Text("${state.done}/${state.total} · "+state.current,color=Violet)
                    OutlinedButton(onClick=model::cancel){Text("Stop analysis")}
                }else{
                    Button(onClick={model.scan(library)},enabled=!state.loading && valid.size<library.size){Text("Analyze next 100")}
                    OutlinedButton(onClick={clear=true},enabled=!state.loading && state.features.isNotEmpty()){Text("Clear analysis cache")}
                }
                state.message?.let{Text(it,color=Muted)}
                if(state.failures.isNotEmpty()){
                    Text("${state.failures.size} failed in last batch",color=MaterialTheme.colorScheme.error)
                    state.failures.take(5).forEach{Text(it,color=Muted,style=MaterialTheme.typography.bodySmall)}
                    if(state.failures.size>5)Text("Additional failures not displayed.",color=Muted)
                }
                Text("Scans up to the first 120 seconds per track. Analysis continues when navigating within the app; Android may stop it when the process is killed. Use Stop before demanding playback or gaming.",color=Muted,style=MaterialTheme.typography.bodyMedium)
            }
        }
        item{
            SectionTitle("Smart mixes")
            NexusPanel{
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    SmartMix.entries.forEach{m->FilterChip(selected=mix==m,onClick={mix=m},label={Text(m.label)})}
                }
                Text("${smart.size} tracks · ranked from current cached analysis",color=Muted)
                if(mix==SmartMix.SIMILAR && audio.currentUri?.let{valid[it]}==null)Text("Play an analyzed library track to generate recommendations.",color=Muted)
                Button(onClick={playback.playPlaylist(smart,false)},enabled=smart.isNotEmpty()){Text("Play mix")}
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    TextButton(onClick={playback.playPlaylist(smart,true)},enabled=smart.isNotEmpty()){Text("Shuffle")}
                    TextButton(onClick={playback.playLibrary(smart,append=true)},enabled=smart.isNotEmpty()){Text("Queue")}
                    TextButton(onClick={playlists.create("Smart mix — "+mix.label,smart.map{it.uri})},enabled=smart.isNotEmpty()&&!playlistState.loading){Text("Save playlist")}
                }
                playlistState.message?.let{Text(it,color=Muted)}
                smart.take(5).forEach{Text(it.title+" · "+it.artist,style=MaterialTheme.typography.bodyMedium)}
                Text("Mixes are ranked, not genre or mood classifications. Saving creates a static playlist snapshot.",color=Muted,style=MaterialTheme.typography.bodyMedium)
            }
        }
        item{
            SectionTitle("Track analysis")
            OutlinedTextField(value=query,onValueChange={query=it},label={Text("Search music")},singleLine=true,modifier=Modifier.fillMaxWidth())
        }
        items(shown,key={it.uri}){t->
            val a=valid[t.uri]
            Surface(color=Panel,shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){
                Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    LibraryArtwork(t.uri,Modifier.size(44.dp),t.modifiedSeconds)
                    Column(Modifier.weight(1f)){
                        Text(t.title,maxLines=2)
                        Text(if(a==null)"Not analyzed" else (a.bpm?.let{decimal(it)+" BPM"} ?: "Tempo uncertain")+" · "+(a.key ?: "Key uncertain"),color=Muted)
                    }
                    if(a!=null)TextButton(onClick={detail=t.uri}){Text("Details")}
                    else TextButton(onClick={model.scan(listOf(t))},enabled=!state.running&&!state.loading){Text("Analyze")}
                }
            }
        }
    }
    detail?.let{uri->valid[uri]?.let{a->
        AlertDialog(onDismissRequest={detail=null},title={Text(library.firstOrNull{it.uri==uri}?.title ?: "Analysis")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Analyzed: "+decimal(a.seconds)+" s")
                Text("Tempo: "+(a.bpm?.let{decimal(it)+" BPM"} ?: "Uncertain"))
                Text("Tempo correlation: "+String.format(Locale.US,"%.2f",a.tempoConfidence))
                Text("Key: "+(a.key ?: "Uncertain")+" · score margin "+String.format(Locale.US,"%.2f",a.keyConfidence))
                Text("RMS: "+decimal(a.rmsDb)+" dBFS · Peak: "+decimal(a.peakDb)+" dBFS")
                Text("Crest factor: "+decimal(a.crestDb)+" dB")
                Text("Relative energy: "+(a.energy*100).toInt()+"/100")
                Text("Near-full-scale samples: "+a.clipped)
                listOf("Bass 20–250 Hz" to a.bass,"Mid 250–2000 Hz" to a.mid,"Upper band >2 kHz" to a.treble).forEach{(label,v)->
                    Text(label+" · "+(v*100).toInt()+"%")
                    LinearProgressIndicator(progress={v.toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                }
                Text("Approximate prefix analysis; RMS is not LUFS, crest factor is not standardized dynamic range, and upper-band coverage depends on downsampling.",color=Muted,style=MaterialTheme.typography.bodySmall)
            }
        },confirmButton={TextButton(onClick={detail=null}){Text("Close")}},dismissButton={TextButton(onClick={detail=null;library.firstOrNull{it.uri==uri}?.let{model.scan(listOf(it),true)}},enabled=!state.running){Text("Reanalyze")}})
    }}
    if(clear)AlertDialog(onDismissRequest={clear=false},title={Text("Clear cached analysis?")},text={Text("Music files and saved playlists will not change.")},
        confirmButton={TextButton(onClick={clear=false;model.clear()}){Text("Clear")}},dismissButton={TextButton(onClick={clear=false}){Text("Cancel")}})
}
