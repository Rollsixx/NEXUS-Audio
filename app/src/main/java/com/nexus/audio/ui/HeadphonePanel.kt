package com.nexus.audio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.dsp.*
import kotlinx.coroutines.*
import java.util.UUID
import java.util.Locale
import kotlin.math.*

@Composable fun HeadphonePanel(){
    val context=LocalContext.current.applicationContext
    val state by HeadphoneRuntime.state.collectAsState()
    val path by AudiophileRuntime.path.collectAsState()
    val quality by AudiophileRuntime.settings.collectAsState()
    val scope=rememberCoroutineScope()
    var draft by remember{mutableStateOf<HeadphoneProfile?>(null)}
    var message by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var delete by remember{mutableStateOf<String?>(null)}
    var exporting by remember{mutableStateOf<HeadphoneProfile?>(null)}
    var impulseTarget by remember{mutableStateOf<HeadphoneProfile?>(null)}
    var name by remember{mutableStateOf("")}
    var selectedBand by remember{mutableIntStateOf(0)}
    var typeMenu by remember{mutableStateOf(false)}
    fun change(fn:(HeadphoneState)->HeadphoneState){runCatching{HeadphoneRuntime.update(context,fn)}.onFailure{message=it.message}}
    fun action(work:suspend ()->Unit){
        if(busy)return
        busy=true;message=null
        scope.launch{try{work()}catch(e:CancellationException){throw e}catch(e:Exception){message=e.message ?: "Profile operation failed"}finally{busy=false}}
    }
    fun edit(p:HeadphoneProfile){draft=p;name=p.name;selectedBand=0}
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)action{
            val p=withContext(Dispatchers.IO){HeadphoneRuntime.importProfile(context,uri,"Imported AutoEQ")}
            edit(p);message="Imported. Review and save the profile."
        }
    }
    val irPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val p=impulseTarget;impulseTarget=null
        if(uri!=null && p!=null)action{
            val ir=withContext(Dispatchers.IO){HeadphoneRuntime.importImpulse(context,uri)}
            draft=p.copy(impulse=ir);message="Impulse loaded. Save to apply."
        }
    }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val p=exporting;exporting=null
        if(uri!=null && p!=null)action{withContext(Dispatchers.IO){HeadphoneRuntime.export(context,uri,p)};message="Profile exported"}
    }
    val route=path.route
    val active=state.resolve(route?.profileKey)
    fun db(x:Float)=String.format(Locale.US,"%+.1f dB",x)
    SectionTitle("Headphone correction")
    NexusPanel {
        SettingRow("Profile correction","Independent of the main DSP switch; unprocessed mode bypasses both.",state.enabled){v->change{it.copy(enabled=v)}}
        SettingRow("Automatic switching","Only use a profile assigned to the observed route.",state.automatic){v->change{it.copy(automatic=v)}}
        SettingRow("Correction headroom","Conservative allowance for EQ and FIR gain.",state.headroom){v->change{it.copy(headroom=v)}}
        Text("Active route: "+(route?.name ?: "Not observed"),color=Muted)
        Text("Selected correction: "+when{quality.unprocessed->"Bypassed by unprocessed mode";active==null->"None";path.inputChannels !in 1..2->active.name+" (waiting for mono/stereo PCM)";else->active.name},color=Violet)
        active?.let{p->
            Text("Correction allowance: "+db(if(state.headroom)-p.headroom(path.inputRate.takeIf{it>0} ?: 48000) else 0f))
            p.impulse?.let{ir->Text(if(path.inputRate==ir.rate)"FIR eligible · ${ir.left.size}/${ir.right.size} taps" else "FIR bypassed until input is ${ir.rate} Hz",color=Muted)}
        }
        Text("When automatic switching is enabled, an unassigned or unknown route has no correction. Lower listening volume before switching profiles.",color=Muted)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Button(onClick={edit(HeadphoneProfile(UUID.randomUUID().toString(),"New profile",listOf(EqBand())))},enabled=!busy && state.profiles.size<50){Text("New")}
            OutlinedButton(onClick={importer.launch(arrayOf("*/*"))},enabled=!busy && state.profiles.size<50){Text("Import AutoEQ / JSON")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let{Text(it,color=Violet)}
        for(p in state.profiles){
            HorizontalDivider(color=Line)
            Text(p.name,style=MaterialTheme.typography.titleMedium)
            Text("${p.bands.size} filters · ${db(p.preampDb)}"+(p.impulse?.let{" · FIR ${it.rate} Hz"} ?: ""),color=Muted)
            if(route!=null && state.bindings[route.profileKey]==p.id)Text("Assigned to current output",color=Violet)
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick={change{it.copy(selected=p.id,automatic=false)}},enabled=!busy){Text(if(!state.automatic && state.selected==p.id)"Selected" else "Select")}
                TextButton(onClick={edit(p)},enabled=!busy){Text("Edit")}
                TextButton(onClick={exporting=p;exporter.launch("headphone-"+p.id.take(8)+".json")},enabled=!busy){Text("Export")}
                TextButton(onClick={delete=p.id},enabled=!busy){Text("Delete")}
            }
            if(route!=null)TextButton(onClick={runCatching{HeadphoneRuntime.bind(context,route.profileKey,if(state.bindings[route.profileKey]==p.id)null else p.id)}.onFailure{message=it.message}},enabled=!busy){
                Text(if(state.bindings[route.profileKey]==p.id)"Unassign current output" else "Assign current output")
            }
        }
        if(state.profiles.isEmpty())Text("Import a correction or create your own profile. No measured headphone database is bundled.",color=Muted)
    }
    draft?.let{p->
        NexusPanel {
            Text("Edit headphone profile",style=MaterialTheme.typography.titleMedium)
            OutlinedTextField(value=name,onValueChange={name=it.take(80)},label={Text("Name")},singleLine=true)
            Text("Profile preamp: "+db(p.preampDb))
            Slider(value=p.preampDb,onValueChange={draft=p.copy(preampDb=it)},valueRange=-40f..6f,enabled=!busy)
            Text("Filter count: ${p.bands.size}/16")
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick={selectedBand=(selectedBand-1).coerceAtLeast(0)},enabled=selectedBand>0){Text("Previous")}
                Text("Band ${if(p.bands.isEmpty())0 else selectedBand+1}")
                TextButton(onClick={selectedBand++},enabled=selectedBand<p.bands.lastIndex){Text("Next")}
            }
            val b=p.bands.getOrNull(selectedBand)
            fun updateBand(v:EqBand){draft=p.copy(bands=p.bands.mapIndexed{i,x->if(i==selectedBand)v.sanitized() else x})}
            if(b!=null){
                SettingRow("Band enabled",b.type.label,b.enabled){updateBand(b.copy(enabled=it))}
                Box{
                    OutlinedButton(onClick={typeMenu=true}){Text(b.type.label)}
                    DropdownMenu(expanded=typeMenu,onDismissRequest={typeMenu=false}){
                        FilterType.entries.forEach{t->DropdownMenuItem(text={Text(t.label)},onClick={typeMenu=false;updateBand(b.copy(type=t))})}
                    }
                }
                Text("Frequency: ${b.frequency.toInt()} Hz")
                Slider(value=log10(b.frequency),onValueChange={updateBand(b.copy(frequency=10f.pow(it)))},valueRange=log10(20f)..log10(20000f))
                if(b.usesGain){Text("Gain: "+db(b.gainDb));Slider(value=b.gainDb,onValueChange={updateBand(b.copy(gainDb=it))},valueRange=-15f..15f)}
                if(b.usesQ){Text("Q: "+String.format(Locale.US,"%.2f",b.q));Slider(value=log10(b.q),onValueChange={updateBand(b.copy(q=10f.pow(it)))},valueRange=-1f..1f)}
                TextButton(onClick={draft=p.copy(bands=p.bands.filterIndexed{i,_->i!=selectedBand});selectedBand=(selectedBand-1).coerceAtLeast(0)}){Text("Remove band")}
            }
            OutlinedButton(onClick={draft=p.copy(bands=p.bands+EqBand());selectedBand=p.bands.size},enabled=p.bands.size<16){Text("Add band")}
            p.impulse?.let{Text("Impulse: ${it.rate} Hz · ${it.left.size}/${it.right.size} taps")}
            OutlinedButton(onClick={impulseTarget=p;irPicker.launch(arrayOf("*/*"))},enabled=!busy){Text("Import short WAV impulse")}
            if(p.impulse!=null)TextButton(onClick={draft=p.copy(impulse=null)}){Text("Remove impulse")}
            Text("Mono/stereo PCM or float WAV, 1–512 frames, matching sample rate only.",color=Muted)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(onClick={runCatching{HeadphoneRuntime.save(context,p.copy(name=name.trim()));draft=null;message="Profile saved"}.onFailure{message=it.message}},enabled=!busy && name.isNotBlank()){Text("Save profile")}
                TextButton(onClick={draft=null},enabled=!busy){Text("Cancel")}
            }
        }
    }
    delete?.let{id->AlertDialog(onDismissRequest={delete=null},title={Text("Delete headphone profile?")},text={Text("Its output assignments will also be removed.")},confirmButton={TextButton(onClick={HeadphoneRuntime.remove(context,id);delete=null}){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})}
}
