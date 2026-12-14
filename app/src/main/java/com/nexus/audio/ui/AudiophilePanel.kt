package com.nexus.audio.ui

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.dsp.*
import com.nexus.audio.playback.AudioDetails
import java.util.Locale

@Composable fun AudiophilePanel(source:AudioDetails,title:String,playing:Boolean,dsp:DspSettings){
    val context=LocalContext.current.applicationContext
    val settings by AudiophileRuntime.settings.collectAsState()
    val tags by AudiophileRuntime.tags.collectAsState()
    val path by AudiophileRuntime.path.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    fun update(transform:(AudiophileSettings)->AudiophileSettings)=AudiophileRuntime.update(context,transform(AudiophileRuntime.settings.value))
    fun db(v:Float)=String.format(Locale.US,"%+.1f dB",v)
    SectionTitle("Audiophile playback")
    NexusPanel {
        SettingRow("Unprocessed / bit-perfect preference","Bypass app DSP, ReplayGain and dither; request compatible USB mixer when available.",settings.unprocessed){ if(it)confirm=true else update{s->s.copy(unprocessed=false)} }
        Text(when {
            !settings.unprocessed->"Standard audio path"
            path.bitPerfectAccepted && path.route?.usb==true->"USB mixer request accepted · hardware equality not verified"
            path.bitPerfectRequested->"USB mixer request not confirmed on active route"
            Build.VERSION.SDK_INT<34->"App bypass only · USB mixer API requires Android 14+"
            else->"App bypass only · compatible exact-format USB output not established"
        },color=Violet)
        Text("Changing this mode reinitializes playback at the current position. Device volume, decoder and system output can still change the signal. Use a low listening volume before switching.",color=Muted)
        HorizontalDivider(color=Line)
        Text("ReplayGain",style=MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            ReplayGainMode.entries.forEach { mode->FilterChip(selected=settings.replayGain==mode,onClick={update{it.copy(replayGain=mode)}},label={Text(mode.label)},enabled=!settings.unprocessed) }
        }
        Text("Track: "+(tags.trackGain?.let(::db) ?: "Not tagged")+" · Album: "+(tags.albumGain?.let(::db) ?: "Not tagged"),color=Muted)
        Text("Applied target: "+db(tags.gain(settings)),color=Violet)
        Text("ReplayGain preamp: "+db(settings.replayPreampDb))
        Slider(value=settings.replayPreampDb,onValueChange={v->update{it.copy(replayPreampDb=v)}},valueRange=-15f..6f,enabled=!settings.unprocessed && settings.replayGain!=ReplayGainMode.OFF)
        SettingRow("ReplayGain peak protection","Limit gain using available tagged peak values.",settings.preventClipping){v->update{it.copy(preventClipping=v)}}
        Text("Album mode falls back to track gain. Untagged files are not normalized; this is not loudness analysis.",color=Muted)
        HorizontalDivider(color=Line)
        SettingRow("TPDF dithering","Optional triangular dither when modified samples are quantized to PCM16.",settings.dither){v->update{it.copy(dither=v)}}
        if(settings.unprocessed)Text("ReplayGain and dithering settings are retained but bypassed.",color=Muted)
    }
    SectionTitle("Signal path inspector")
    NexusPanel {
        Text(title.ifBlank{"No track selected"},style=MaterialTheme.typography.titleMedium)
        val rate=source.sampleRate?.let{"$it Hz"} ?: "Unknown"
        val depth=source.bitDepth?.let{"$it-bit"} ?: "Bit depth not reported"
        Text("Source: "+(source.mime ?: "Unknown codec")+" · "+rate+" · "+depth,color=Muted)
        Text("Decoded input: "+if(path.inputRate>0)"${path.inputRate} Hz · ${path.inputEncoding} · ${path.inputChannels} ch" else "Not observed")
        Text("Processing: "+when{
            settings.unprocessed->"App effects bypassed"
            dsp.enabled->"Floating-point DSP requested"
            settings.replayGain!=ReplayGainMode.OFF->"ReplayGain only (tag-dependent)"
            else->"No app effects requested"
        })
        Text("AudioTrack: "+if(path.outputRate>0)"${path.outputRate} Hz · ${path.outputEncoding} · ${path.outputChannels} ch" else "Not observed")
        Text("Active route: "+(path.route?.let{it.kind+" · "+it.name} ?: "Not reported"),color=Violet)
        Text(if(path.gaplessTrim)"Encoder delay/padding reported; PCM16 trimming path selected." else "Continuous Media3 queue; no encoder trim metadata reported.",color=Muted)
        if(!playing)Text("Paused or idle: output values may describe the last configured track.",color=Muted)
        Text("AudioTrack parameters are not measured DAC output. Android may resample or alter the signal after AudioTrack.",color=Muted)
    }
    SectionTitle("Connected outputs")
    NexusPanel {
        if(path.connected.isEmpty())Text("No device capabilities reported",color=Muted)
        path.connected.forEach { device->
            Text(device.kind+" · "+device.name,style=MaterialTheme.typography.titleMedium)
            if(path.route?.id==device.id)Text("Active AudioTrack route",color=Violet)
            Text("Reported rates: "+device.rates.joinToString().ifBlank{"Unspecified"}+" Hz",color=Muted)
            Text("Reported encodings: "+device.encodings.joinToString { encodingLabel(it) }.ifBlank{"Unspecified"},color=Muted)
            Text("Reported channels: "+device.channels.joinToString().ifBlank{"Unspecified"},color=Muted)
            if(device.usb)Text(if(device.bitPerfectFormats.isEmpty())"No bit-perfect mixer profile reported" else "Advertised bit-perfect profiles: "+device.bitPerfectFormats.joinToString("; "),color=Muted)
            HorizontalDivider(color=Line)
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Enable unprocessed playback?")},text={Text("DSP, ReplayGain and dither will be bypassed. Compatible USB bit-perfect mixer requests can change volume behavior. Lower the volume or use the DAC's hardware volume control first. Playback will briefly reinitialize.")},
        confirmButton={TextButton(onClick={confirm=false;update{it.copy(unprocessed=true)}}){Text("Enable")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}
