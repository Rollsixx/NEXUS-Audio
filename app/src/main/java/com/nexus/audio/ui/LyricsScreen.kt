package com.nexus.audio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexus.audio.library.rememberArtworkAccent
import com.nexus.audio.lyrics.*
import com.nexus.audio.playback.*

@Composable fun LyricsScreen(audio: PlaybackState, playback: PlaybackViewModel, model: LyricsViewModel, motion: Boolean, dismiss: () -> Unit) {
    val state by model.state.collectAsState()
    val uri = audio.currentUri
    LaunchedEffect(uri) { model.select(uri) }
    val current = state.takeIf { it.uri == uri }
    val lyrics = current?.lyrics
    val active = lyrics?.activeIndex(audio.positionMs,current?.offsetMs ?: 0) ?: -1
    val list = rememberLazyListState()
    var follow by rememberSaveable { mutableStateOf(true) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var options by rememberSaveable { mutableStateOf(false) }
    val accent = rememberArtworkAccent(uri,audio.artworkVersion)
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        val captured = target
        target = null
        if(file != null && captured != null && captured == uri) model.importFile(captured,file)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { selected ->
        val captured = target
        target = null
        if(selected != null && captured != null && captured == uri) model.findFolder(captured,selected)
    }
    LaunchedEffect(uri,active,follow,lyrics) {
        if(follow && active>=0) {
            val index=(active-1).coerceAtLeast(0)
            if(motion) list.animateScrollToItem(index) else list.scrollToItem(index)
        }
    }
    Dialog(onDismissRequest=dismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=Obsidian) {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha=.19f),Obsidian,Obsidian))).safeDrawingPadding().padding(20.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    TextButton(onClick=dismiss) { Text("‹ Player") }
                    Column(Modifier.weight(1f)) { Text("LYRICS",color=accent,style=MaterialTheme.typography.labelMedium); Text(audio.title.ifBlank { "No track" },maxLines=1) }
                    TextButton(onClick={options=true},enabled=uri!=null) { Text("Options") }
                }
                if(current?.loading==true) LinearProgressIndicator(Modifier.fillMaxWidth())
                current?.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                if(lyrics==null || lyrics.lines.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(if(current?.loading==true) "Looking for lyrics…" else "No lyrics found",style=MaterialTheme.typography.headlineMedium)
                            Text("Import an LRC or TXT file, or select the song's folder.",color=Muted)
                            Button(onClick={target=uri;importFile.launch(arrayOf("*/*"))},enabled=uri!=null) { Text("Import lyrics") }
                            OutlinedButton(onClick={target=uri;folder.launch(null)},enabled=uri!=null) { Text("Find in folder") }
                        }
                    }
                } else {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(current?.source.orEmpty() + if(lyrics.synchronized) " · Synced" else " · Plain text",color=Muted,modifier=Modifier.weight(1f))
                        if(lyrics.synchronized) FilterChip(selected=follow,onClick={follow=!follow},label={Text("Follow")})
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,verticalArrangement=Arrangement.spacedBy(18.dp),contentPadding=PaddingValues(vertical=28.dp)) {
                        itemsIndexed(lyrics.lines) { i,line ->
                            val selected=i==active
                            val wordPosition=audio.positionMs+lyrics.offsetMs+(current?.offsetMs ?: 0)
                            val text=if(selected && line.words.isNotEmpty()) buildAnnotatedString {
                                line.words.forEach { word -> withStyle(SpanStyle(color=if(word.timeMs<=wordPosition) accent else Color.White)) { append(word.text) } }
                            } else buildAnnotatedString { append(line.text.ifBlank { "♪" }) }
                            Text(text,style=MaterialTheme.typography.headlineMedium,fontWeight=if(selected) FontWeight.Bold else FontWeight.Normal,
                                color=if(selected) accent else if(lyrics.synchronized) Muted else Color.White,
                                modifier=Modifier.fillMaxWidth().clickable(enabled=audio.seekable && line.timeMs!=null) {
                                    lyrics.seekTime(i,current?.offsetMs ?: 0)?.let(playback::seek)
                                })
                        }
                    }
                }
                val fraction=if(audio.durationMs>0)(audio.positionMs.toDouble()/audio.durationMs).toFloat().coerceIn(0f,1f) else 0f
                LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth(),color=accent)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Text(formatPlaybackTime(audio.positionMs),color=Muted)
                    IconButton(onClick=playback::togglePlay,enabled=audio.hasTrack) { TransportGlyph(if(audio.playRequested) "pause" else "play",accent) }
                    Text(formatPlaybackTime(audio.durationMs),color=Muted)
                }
            }
        }
    }
    if(options) AlertDialog(onDismissRequest={options=false},title={Text("Lyrics options")},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Timing correction: ${current?.offsetMs ?: 0} ms")
            Text("Positive offset advances the lyrics; negative delays them.",color=Muted,style=MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                TextButton(onClick={model.adjust(-250)},enabled=lyrics?.synchronized==true) { Text("−250") }
                TextButton(onClick={model.adjust(-(current?.offsetMs ?: 0))},enabled=lyrics?.synchronized==true) { Text("Reset") }
                TextButton(onClick={model.adjust(250)},enabled=lyrics?.synchronized==true) { Text("+250") }
            }
            TextButton(onClick={options=false;target=uri;importFile.launch(arrayOf("*/*"))},enabled=uri!=null) { Text("Import LRC / TXT") }
            TextButton(onClick={options=false;target=uri;folder.launch(null)},enabled=uri!=null) { Text("Find matching sidecar in folder") }
            TextButton(onClick={options=false;uri?.let(model::reset)},enabled=uri!=null) { Text("Remove imported lyrics and rediscover") }
        }
    },confirmButton={TextButton(onClick={options=false}) { Text("Done") }})
}
