package com.nexus.audio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.dsp.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.*

private fun fmt(value:Float,digits:Int=1)=String.format(Locale.US,"%."+digits+"f",value)
private fun freq(value:Float)=if(value>=1000)fmt(value/1000,2)+" kHz" else fmt(value,1)+" Hz"

@Composable fun EqualizerPanel(settings:DspSettings,sampleRate:Int) {
    val context=LocalContext.current.applicationContext
    val store=remember(context){EqPresetStore(context)}
    val scope=rememberCoroutineScope()
    val eq=settings.eq
    val rate=sampleRate.takeIf { it>=100 } ?: 48000
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var typeMenu by remember { mutableStateOf(false) }
    var presets by remember { mutableStateOf(emptyList<EqPreset>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var nameDialog by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf<EqPreset?>(null) }
    var reset by remember { mutableStateOf(false) }
    fun change(transform:(EqSettings)->EqSettings) {
        val current=DspRuntime.settings.value
        DspRuntime.update(context,current.copy(eq=transform(current.eq)))
    }
    fun edit(index:Int,transform:(EqBand)->EqBand) = change { s ->
        s.withBands(s.bands.mapIndexed { i,b->if(i==index)transform(b) else b })
    }
    fun operation(success:String,action:()->List<EqPreset>) {
        if(busy)return
        busy=true;message=null
        scope.launch {
            try {presets=withContext(Dispatchers.IO){action()};message=success}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message ?: "Preset operation failed"}
            finally {busy=false}
        }
    }
    LaunchedEffect(store){presets=withContext(Dispatchers.IO){store.list()}}
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
        if(uri!=null)operation("Preset imported. Select Apply to use it."){store.import(uri)}
    }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri ->
        val p=exporting;exporting=null
        if(uri!=null && p!=null)operation("Preset exported"){store.export(uri,p);store.list()}
    }
    val index=selected.coerceIn(0,(eq.bands.size-1).coerceAtLeast(0))
    val band=eq.bands.getOrNull(index)
    val response=remember(eq,rate){eqResponse(eq,rate)}
    SectionTitle("Advanced equalizer")
    NexusPanel {
        SettingRow("Equalizer",if(eq.enabled)"Enabled in the DSP chain" else "EQ bypassed",eq.enabled){v->change{it.copy(enabled=v)}}
        if(!settings.enabled)Text("Master DSP is bypassed. Enable DSP to hear EQ changes.",color=Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            EqMode.entries.forEach { mode->FilterChip(selected=eq.mode==mode,onClick={selected=0;change{it.copy(mode=mode)}},label={Text(mode.label)}) }
        }
        Text("Calculated EQ response · ${if(sampleRate>0)rate.toString()+" Hz PCM" else "48 kHz reference"}",color=Muted,style=MaterialTheme.typography.bodyMedium)
        EqResponsePlot(response)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text("20 Hz",color=Muted,style=MaterialTheme.typography.labelSmall)
            Text("Log frequency",color=Muted,style=MaterialTheme.typography.labelSmall)
            Text(freq(response.lastOrNull()?.first ?: 20000f),color=Muted,style=MaterialTheme.typography.labelSmall)
        }
        Text("EQ boost allowance: "+fmt(eq.boostBoundDb)+" dB · conservative sum of section maxima",color=Violet)
        Text("Graph shows EQ only, before headroom, bass and dynamics. Bands at or above Nyquist are skipped.",color=Muted,style=MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            eq.bands.forEachIndexed { i,b ->
                FilterChip(selected=index==i,onClick={selected=i},label={
                    Text(if(eq.mode==EqMode.PARAMETRIC)"${i+1} · "+freq(b.frequency) else freq(b.frequency))
                })
            }
        }
        if(band!=null) {
            Text("Band ${index+1} · "+band.type.label,style=MaterialTheme.typography.titleMedium)
            SettingRow("Band enabled",if(band.enabled)"Included in EQ" else "Individually bypassed",band.enabled){v->edit(index){it.copy(enabled=v)}}
            if(eq.mode==EqMode.PARAMETRIC) {
                Box {
                    OutlinedButton(onClick={typeMenu=true}){Text(band.type.label)}
                    DropdownMenu(expanded=typeMenu,onDismissRequest={typeMenu=false}){
                        FilterType.entries.forEach{type->DropdownMenuItem(text={Text(type.label)},onClick={typeMenu=false;edit(index){it.copy(type=type)}})}
                    }
                }
                EqControl("Frequency",log10(band.frequency),log10(20f)..log10(20000f),freq(band.frequency)){v->edit(index){it.copy(frequency=10f.pow(v))}}
            }
            if(band.usesGain) EqControl("Gain",band.gainDb,-15f..15f,fmt(band.gainDb)+" dB"){v->edit(index){it.copy(gainDb=v)}}
            if(eq.mode==EqMode.PARAMETRIC && band.usesQ)EqControl("Q",log10(band.q),-1f..1f,fmt(band.q,2)){v->edit(index){it.copy(q=10f.pow(v))}}
            if(!band.usesQ)Text("Shelf slope fixed at S = 1.",color=Muted)
            if(eq.mode==EqMode.PARAMETRIC)TextButton(onClick={change{it.withBands(it.bands.filterIndexed{i,_->i!=index})};selected=(index-1).coerceAtLeast(0)}){Text("Remove band")}
        }
        if(eq.mode==EqMode.PARAMETRIC)OutlinedButton(onClick={change{it.withBands(it.bands+EqBand())};selected=eq.bands.size},enabled=eq.bands.size<16){Text("Add band (${eq.bands.size}/16)")}
        if(eq.mode!=EqMode.PARAMETRIC) {
            Text("Graphic band gains",style=MaterialTheme.typography.titleMedium)
            eq.bands.forEachIndexed { i,b ->
                EqControl(freq(b.frequency),b.gainDb,-15f..15f,fmt(b.gainDb)+" dB"+if(!b.enabled)" · off" else ""){v->edit(i){it.copy(gainDb=v)}}
            }
        }
        OutlinedButton(onClick={reset=true}){Text("Reset current EQ mode")}
    }
    SectionTitle("EQ presets")
    NexusPanel {
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button(onClick={renameId=null;name="";nameDialog=true},enabled=!busy && presets.size<100){Text("Save preset")}
            OutlinedButton(onClick={importer.launch(arrayOf("application/json","text/plain","application/octet-stream"))},enabled=!busy){Text("Import JSON")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let{Text(it,color=Violet)}
        if(presets.isEmpty())Text("No saved presets",color=Muted)
        presets.forEach { p ->
            HorizontalDivider(color=Line)
            Text(p.name,style=MaterialTheme.typography.titleMedium)
            Text(p.eq.mode.label+" · "+p.eq.bands.size+" bands",color=Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick={change{p.eq};selected=0;message="Applied "+p.name},enabled=!busy){Text("Apply")}
                TextButton(onClick={renameId=p.id;name=p.name;nameDialog=true},enabled=!busy){Text("Rename")}
                TextButton(onClick={exporting=p;exporter.launch(p.name.replace(Regex("[^A-Za-z0-9._ -]"),"_")+".json")},enabled=!busy){Text("Export")}
                TextButton(onClick={deleteId=p.id},enabled=!busy){Text("Delete")}
            }
        }
    }
    if(nameDialog)AlertDialog(onDismissRequest={nameDialog=false},title={Text(if(renameId==null)"Save EQ preset" else "Rename preset")},text={
        OutlinedTextField(value=name,onValueChange={name=it.take(80)},label={Text("Name")},singleLine=true)
    },confirmButton={TextButton(enabled=name.isNotBlank()&&!busy,onClick={
        val id=renameId;val title=name;val snapshot=eq;nameDialog=false
        operation(if(id==null)"Preset saved" else "Preset renamed"){if(id==null)store.save(title,snapshot) else store.rename(id,title)}
    }){Text("Save")}},dismissButton={TextButton(onClick={nameDialog=false}){Text("Cancel")}})
    deleteId?.let{id->AlertDialog(onDismissRequest={deleteId=null},title={Text("Delete preset?")},text={Text("Current EQ settings will not change.")},
        confirmButton={TextButton(onClick={deleteId=null;operation("Preset deleted"){store.remove(id)}}){Text("Delete")}},
        dismissButton={TextButton(onClick={deleteId=null}){Text("Cancel")}})}
    if(reset)AlertDialog(onDismissRequest={reset=false},title={Text("Reset current mode?")},text={Text("Other EQ modes and saved presets remain unchanged.")},
        confirmButton={TextButton(onClick={reset=false;selected=0;change{it.withBands(EqSettings(mode=it.mode).bands)}}){Text("Reset")}},
        dismissButton={TextButton(onClick={reset=false}){Text("Cancel")}})
}
@Composable private fun EqControl(label:String,value:Float,range:ClosedFloatingPointRange<Float>,display:String,change:(Float)->Unit){
    Column {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,modifier=Modifier.weight(1f));Text(display,color=Violet)}
        Slider(value=value.coerceIn(range.start,range.endInclusive),onValueChange=change,valueRange=range)
    }
}
@Composable private fun EqResponsePlot(points:List<Pair<Float,Float>>) {
    val bound=max(18f,points.maxOfOrNull { abs(it.second).coerceAtMost(120f) } ?: 18f)
    Canvas(Modifier.fillMaxWidth().height(160.dp)){
        for(i in 0..6){val y=size.height*i/6;drawLine(if(i==3)Muted else Line,Offset(0f,y),Offset(size.width,y))}
        val end=points.lastOrNull()?.first ?: 20000f
        fun x(f:Float)=((log10(f)-log10(20f))/(log10(end)-log10(20f))).coerceIn(0f,1f)*size.width
        for(f in listOf(20f,50f,100f,200f,500f,1000f,2000f,5000f,10000f,20000f).filter{it<=end})drawLine(Line,Offset(x(f),0f),Offset(x(f),size.height))
        val path=Path()
        points.forEachIndexed{i,p->
            val y=(1-(p.second.coerceIn(-bound,bound)+bound)/(2*bound))*size.height
            if(i==0)path.moveTo(x(p.first),y) else path.lineTo(x(p.first),y)
        }
        drawPath(path,Violet,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
    Text("Display range ±"+fmt(bound,0)+" dB · center 0 dB",color=Muted,style=MaterialTheme.typography.labelSmall)
}
