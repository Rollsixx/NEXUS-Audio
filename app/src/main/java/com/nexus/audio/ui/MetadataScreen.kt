package com.nexus.audio.ui

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexus.audio.library.*
import com.nexus.audio.metadata.*
import com.nexus.audio.playback.*

@Composable fun MetadataEditor(tracks:List<LibraryTrack>,model:MetadataViewModel,playback:PlaybackViewModel,refresh:()->Unit,dismiss:()->Unit) {
    val state by model.state.collectAsState()
    val audio by playback.state.collectAsState()
    val context=LocalContext.current
    val single=tracks.singleOrNull()
    val supported=tracks.all { it.fileName.substringAfterLast('.').lowercase() in listOf("mp3","flac") }
    val fields=remember(tracks){ mutableStateMapOf<TagField,String>() }
    val chosen=remember(tracks){ mutableStateMapOf<TagField,Boolean>() }
    var cover by rememberSaveable { mutableStateOf(CoverMode.KEEP) }
    var fileName by rememberSaveable { mutableStateOf(single?.fileName?.substringBeforeLast('.')?.plus(" (edited)").orEmpty()) }
    var renameName by rememberSaveable { mutableStateOf(single?.fileName.orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    var renameConfirm by remember { mutableStateOf(false) }
    var permissionError by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf(AudioDetails()) }
    var initialized by remember(tracks) { mutableStateOf(false) }
    LaunchedEffect(tracks) {
        model.read(single)
        if(single!=null) details=try { readAudioDetails(context,single.uri) } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(_:Exception) { AudioDetails() }
    }
    LaunchedEffect(state.loadedUri,state.busy) {
        if(!initialized && !state.busy && single!=null && state.loadedUri==single.uri) {
            fields.putAll(state.tags);initialized=true
        }
    }
    val picked=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) { model.loadCover(uri);cover=CoverMode.REPLACE }
    }
    val renameRequest=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK && single!=null) {
            if(playback.state.value.queue.any { it.uri==single.uri }) permissionError="Remove this track from the playback queue before renaming."
            else model.rename(single,renameName,refresh)
        } else permissionError="File-write permission was not granted."
    }
    val changes=fields.filterKeys { chosen[it]==true }.toMutableMap().apply { chosen.filterValues { it }.keys.forEach { putIfAbsent(it,"") } }
    val validation=validateTags(changes)
    val ext=single?.fileName?.substringAfterLast('.',"").orEmpty()
    val canSave=supported && !state.busy && tracks.isNotEmpty() && tracks.size<=50 && validation==null &&
        (changes.isNotEmpty() || cover!=CoverMode.KEEP) && (cover!=CoverMode.REPLACE || state.cover!=null) &&
        (single==null || safeName(fileName,ext)!=null)
    Dialog(onDismissRequest={if(!state.busy)dismiss()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=Obsidian) {
            LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick=dismiss,enabled=!state.busy){Text("‹ Library")}
                        Text("Metadata editor",style=MaterialTheme.typography.titleLarge)
                    }
                    Text(if(single!=null)single.fileName else "${tracks.size} tracks selected",color=Muted)
                    Text("Only checked fields change. Blank checked fields remove their tag. Edited copies preserve your originals.",color=Muted)
                    if(!supported)Text("Embedded writing supports MP3 and native FLAC only.",color=MaterialTheme.colorScheme.error)
                    if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.message?.let { Text(it,color=Violet) }
                    permissionError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                }
                if(single!=null) item {
                    LibraryArtwork(single.uri,Modifier.size(112.dp),single.modifiedSeconds)
                    Text("Metadata validation",style=MaterialTheme.typography.titleMedium)
                    if(initialized) {
                        val missing=listOf(TagField.TITLE,TagField.ARTIST,TagField.ALBUM,TagField.GENRE).filter { state.tags[it].isNullOrBlank() }
                        Text(if(missing.isEmpty())"Core tags present" else "Missing: "+missing.joinToString { it.label },color=Muted)
                    }
                    Text("Source audio information",style=MaterialTheme.typography.titleMedium)
                    Text(listOf(details.mime ?: "Unknown codec",details.sampleRate?.let { "$it Hz" } ?: "Unknown sample rate",
                        details.channels?.let { "$it channels" } ?: "Unknown channels",details.bitrate?.let { "${it/1000} kbps" } ?: "Unknown bitrate").joinToString(" · "),color=Muted)
                    Text(formatPlaybackTime(single.durationMs)+" · "+single.sizeBytes+" bytes",color=Muted)
                }
                items(TagField.entries.toList(),key={it.name}){ field ->
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        Checkbox(checked=chosen[field]==true,onCheckedChange={chosen[field]=it},enabled=!state.busy && supported)
                        OutlinedTextField(value=fields[field].orEmpty(),onValueChange={fields[field]=it.take(4096);chosen[field]=true},
                            label={Text(field.label)},singleLine=true,enabled=!state.busy && supported,modifier=Modifier.weight(1f))
                    }
                }
                item {
                    Text("Embedded artwork",style=MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=cover==CoverMode.KEEP,onClick={cover=CoverMode.KEEP},label={Text("Keep")},enabled=!state.busy && supported)
                        FilterChip(selected=cover==CoverMode.REMOVE,onClick={cover=CoverMode.REMOVE},label={Text("Remove all")},enabled=!state.busy && supported)
                    }
                    OutlinedButton(onClick={picked.launch(arrayOf("image/jpeg","image/png"))},enabled=!state.busy && supported){Text("Choose replacement")}
                    if(cover==CoverMode.REPLACE)Text(state.cover?.let { "Replacement: ${it.width} × ${it.height}" } ?: "No valid image selected",color=Muted)
                    if(single!=null)OutlinedTextField(value=fileName,onValueChange={fileName=it},label={Text("Edited copy filename")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.busy)
                    validation?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    Button(onClick={confirm=true},enabled=canSave,modifier=Modifier.fillMaxWidth()){Text("Save verified edited cop"+if(tracks.size==1)"y" else "ies")}
                    Text("Copies are saved to Music/NEXUS Audio/Edited. An original-file backup is retained privately (2 GiB total limit); manage it under Metadata backups.",color=Muted)
                }
                if(single!=null) item {
                    HorizontalDivider()
                    Text("Rename existing file",style=MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value=renameName,onValueChange={renameName=it},label={Text("Filename")},singleLine=true,enabled=!state.busy,modifier=Modifier.fillMaxWidth())
                    val queued=audio.queue.any { it.uri==single.uri }
                    if(queued) Text("Remove this track from the queue before renaming.",color=Muted)
                    if(Build.VERSION.SDK_INT<30)Text("Existing-file rename requires Android 11+. Edited-copy naming is available on Android 10.",color=Muted)
                    OutlinedButton(onClick={renameConfirm=true},enabled=Build.VERSION.SDK_INT>=30 && !state.busy && !queued && ext.isNotBlank() && safeName(renameName,ext)!=null){Text("Rename original")}
                }
            }
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Save edited copies?")},text={Text("Create ${tracks.size} new audio file(s), preserving original files and retaining full backups. This requires extra storage.")},
        confirmButton={TextButton(onClick={confirm=false;model.save(tracks,TagChanges(changes,cover,state.cover),fileName,refresh)}){Text("Save copies")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
    if(renameConfirm && single!=null) AlertDialog(onDismissRequest={renameConfirm=false},title={Text("Rename original file?")},text={Text("Android will request write permission. The audio contents will not be changed.")},
        confirmButton={TextButton(onClick={
            renameConfirm=false
            if(Build.VERSION.SDK_INT>=30) runCatching {
                val request=MediaStore.createWriteRequest(context.contentResolver,listOf(Uri.parse(single.uri)))
                renameRequest.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }.onFailure { permissionError=it.message ?: "Unable to request file-write permission" }
        }){Text("Continue")}},dismissButton={TextButton(onClick={renameConfirm=false}){Text("Cancel")}})
}

@Composable fun MetadataBackups(model:MetadataViewModel,dismiss:()->Unit) {
    val state by model.state.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<MetadataBackup?>(null) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id=selected;selected=null
        if(uri!=null && id!=null)model.export(id,uri)
    }
    LaunchedEffect(Unit){model.backups()}
    Dialog(onDismissRequest={if(!state.busy)dismiss()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=Obsidian) {
            LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item {
                    TextButton(onClick=dismiss,enabled=!state.busy){Text("‹ Library")}
                    PageHeader("RECOVERY","Metadata backups","Full original files. Export to restore manually, or remove private backups to reclaim storage.")
                    if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.message?.let { Text(it,color=Violet) }
                    if(state.backups.isEmpty())Text("No backups",color=Muted)
                }
                items(state.backups,key={it.id}){ b ->
                    NexusPanel {
                        Text(b.name);Text("${b.size} bytes",color=Muted)
                        Row {
                            TextButton(onClick={selected=b.id;export.launch(b.name)},enabled=!state.busy){Text("Export original")}
                            TextButton(onClick={remove=b},enabled=!state.busy){Text("Delete backup")}
                        }
                    }
                }
            }
        }
    }
    remove?.let { b -> AlertDialog(onDismissRequest={remove=null},title={Text("Delete private backup?")},text={Text("Your shared music files will not be deleted.")},
        confirmButton={TextButton(onClick={remove=null;model.delete(b.id)}){Text("Delete")}},dismissButton={TextButton(onClick={remove=null}){Text("Cancel")}}) }
}
