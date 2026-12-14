package com.nexus.audio.ui

import android.content.Intent
import android.os.Process
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.backup.*
import com.nexus.audio.playback.PlaybackService
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale

@Composable fun BackupScreen(back:()->Unit){
    val activity=LocalActivity.current
    val context=LocalContext.current.applicationContext
    val repo=remember(context){BackupRepository(context)}
    val scope=rememberCoroutineScope()
    var selected by remember{mutableStateOf(BackupGroup.entries.toSet())}
    var imported by remember{mutableStateOf<Map<BackupGroup,JSONObject>?>(null)}
    var restoreGroups by remember{mutableStateOf(emptySet<BackupGroup>())}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf(BackupRuntime.notice(context))}
    var storage by remember{mutableStateOf(emptyList<StorageUsage>())}
    var pending by remember{mutableStateOf(BackupRuntime.hasPending(context))}
    var confirmation by remember{mutableStateOf("")}
    var resetText by remember{mutableStateOf("")}
    fun operation(work:suspend ()->Unit){
        if(busy)return
        busy=true
        scope.launch{
            try{work();storage=withContext(Dispatchers.IO){BackupRuntime.storage(context)}}
            catch(e:CancellationException){throw e}
            catch(e:Exception){message=e.message ?: "Backup operation failed"}
            finally{busy=false}
        }
    }
    LaunchedEffect(Unit){storage=withContext(Dispatchers.IO){BackupRuntime.storage(context)}}
    BackHandler(enabled=!busy,onBack=back)
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)operation{
            val groups=selected
            withContext(Dispatchers.IO){repo.export(uri,groups)}
            message="Backup exported. Keep the file somewhere safe."
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)operation{
            imported=null;restoreGroups=emptySet()
            val data=withContext(Dispatchers.IO){repo.read(uri)}
            imported=data;restoreGroups=data.keys;message="Integrity and structure checks passed. Review the categories before restoring."
        }
    }
    ScreenColumn{
        TextButton(onClick=back,enabled=!busy){Text("‹ Settings")}
        PageHeader("LOCAL DATA MANAGEMENT","Backup and settings","Protect your app data without an account or cloud service.")
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let{NexusPanel{Text(it,color=Violet);TextButton(onClick={message=null;BackupRuntime.dismissNotice(context)}){Text("Dismiss")}}}
        if(pending)NexusPanel{
            Text("Restore or reset staged",style=MaterialTheme.typography.titleMedium,color=Violet)
            Text("Selected data will be replaced on the next fresh launch. Playback must stop; save anything important before closing.",color=Muted)
            Button(onClick={confirmation="restart"},enabled=!busy){Text("Close app to apply")}
            TextButton(onClick={operation{withContext(Dispatchers.IO){BackupRuntime.cancelPending(context)};pending=false;message="Pending change cancelled"}},enabled=!busy){Text("Cancel pending change")}
        }
        SectionTitle("Create backup")
        NexusPanel{
            BackupGroup.entries.forEach{g->
                Row(Modifier.fillMaxWidth()){
                    Checkbox(checked=g in selected,onCheckedChange={on->selected=if(on)selected+g else selected-g},enabled=!busy&&!pending)
                    Text(g.label,modifier=Modifier.padding(top=12.dp))
                }
            }
            Button(onClick={export.launch("nexus-audio-backup.json")},enabled=selected.isNotEmpty()&&!busy&&!pending){Text("Export selected data")}
            Text("Versioned JSON, up to 32 MiB. SHA-256 detects accidental corruption; it does not authenticate the sender. Not encrypted. Includes local track references and, if selected, private listening data and device assignments.",color=Muted)
            Text("Music files, original-audio safety copies, Android permissions and rebuildable artwork/library caches are not included.",color=Muted)
        }
        SectionTitle("Restore backup")
        NexusPanel{
            OutlinedButton(onClick={importer.launch(arrayOf("application/json","text/plain","application/octet-stream"))},enabled=!busy&&!pending){Text("Open and verify backup")}
            imported?.let{data->
                Text("Verified categories",style=MaterialTheme.typography.titleMedium)
                for(g in BackupGroup.entries.filter{it in data}){
                    Row(Modifier.fillMaxWidth()){
                        Checkbox(checked=g in restoreGroups,onCheckedChange={on->restoreGroups=if(on)restoreGroups+g else restoreGroups-g},enabled=!busy&&!pending)
                        Text(g.label,modifier=Modifier.padding(top=12.dp))
                    }
                }
                Button(onClick={confirmation="restore"},enabled=restoreGroups.isNotEmpty()&&!busy&&!pending){Text("Stage selected restoration")}
                Text("Selected categories replace current data; unselected categories stay unchanged. Track references may need the same device/library and permissions. Restored audio settings and tracking preferences may differ from your current ones.",color=Muted)
            }
        }
        SectionTitle("Storage management")
        NexusPanel{
            for(s in storage)Text(s.name+" · "+String.format(Locale.US,"%.2f MiB",s.bytes/1048576.0))
            TextButton(onClick={operation{}},enabled=!busy){Text("Refresh storage usage")}
            Text("Music analysis and listening history can be cleared in their own screens. Metadata original-audio copies can be exported or deleted from Metadata backups. Library index is rebuilt when settings are restored or reset.",color=Muted)
        }
        SectionTitle("Advanced settings")
        NexusPanel{
            Text("Appearance, playback queue, audio processing, headphone routing and privacy settings can be backed up independently. Use Audio Lab and Listening analytics to change active behavior.",color=Muted)
            OutlinedButton(onClick={confirmation="reset";resetText=""},enabled=!busy&&!pending){Text("Factory reset app data")}
            Text("Resets all supported app data, including playlists, lyrics, audio settings, notes, analysis and history. Your music and original-audio safety copies are preserved. Android permissions are not reset.",color=Muted)
        }
    }
    if(confirmation.isNotEmpty()){
        val action=confirmation
        AlertDialog(onDismissRequest={confirmation=""},title={Text(when(action){"reset"->"Reset NEXUS Audio?";"restore"->"Replace selected data?";else->"Close and apply changes?"})},
            text={
                Column{
                    Text(when(action){
                        "reset"->"Export a backup first. Type RESET to confirm."
                        "restore"->"Current data in selected categories will be replaced after restart. A local rollback snapshot is created first."
                        else->"Playback stops and the app closes. Open NEXUS Audio again to apply the staged operation."
                    })
                    if(action=="reset")OutlinedTextField(value=resetText,onValueChange={resetText=it},label={Text("Type RESET")},singleLine=true)
                }
            },confirmButton={TextButton(enabled=action!="reset" || resetText=="RESET",onClick={
                confirmation=""
                when(action){
                    "reset"->operation{withContext(Dispatchers.IO){BackupRuntime.stage(context,repo.empty(BackupGroup.entries.toSet()))};pending=true;message="Reset staged. Close and reopen to apply."}
                    "restore"->operation{
                        val data=requireNotNull(imported).filterKeys{it in restoreGroups}
                        withContext(Dispatchers.IO){BackupRuntime.stage(context,data)}
                        pending=true;imported=null;message="Restore staged. Close and reopen to apply."
                    }
                    "restart"->{if(activity!=null){activity.stopService(Intent(activity,PlaybackService::class.java));activity.finishAndRemoveTask();Process.killProcess(Process.myPid())}else message="Close the app and reopen it to apply the staged operation."}
                }
            }){Text(if(action=="restart")"Close app" else "Confirm")}},dismissButton={TextButton(onClick={confirmation=""}){Text("Cancel")}})
    }
}
