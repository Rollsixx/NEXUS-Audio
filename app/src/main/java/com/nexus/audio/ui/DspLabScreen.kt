package com.nexus.audio.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.audio.dsp.*
import com.nexus.audio.playback.AudioDetails
import kotlinx.coroutines.delay
import java.util.Locale

private fun number(value:Float, decimals:Int=1):String=String.format(Locale.US,"%."+decimals+"f",value)
private fun db(value:Float):String=number(value)+" dB"
private fun hz(value:Float):String=if(value>=1000)number(value/1000,1)+"k" else number(value,0)

@Composable fun DspLabScreen(playing:Boolean,source:AudioDetails,title:String,onStudio:()->Unit) {
    val context=LocalContext.current.applicationContext
    val settings by DspRuntime.settings.collectAsState()
    val meter by DspRuntime.meters.collectAsState()
    val path by AudiophileRuntime.path.collectAsState()
    val quality by AudiophileRuntime.settings.collectAsState()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var reset by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        DspRuntime.labVisible=true
        onDispose { DspRuntime.labVisible=false }
    }
    LaunchedEffect(Unit) {
        while(true){now=SystemClock.elapsedRealtime();delay(250)}
    }
    fun change(transform:(DspSettings)->DspSettings) { DspRuntime.update(context,transform(DspRuntime.settings.value)) }
    val fresh=playing && meter.updatedAtMs>0 && now-meter.updatedAtMs<1500
    val live=if(fresh)meter else DspMeter()
    ScreenColumn {
        PageHeader("SOUND CONTROL","Audio Lab","Real-time processing of decoded PCM audio.")
        Button(onClick=onStudio,modifier=Modifier.fillMaxWidth()){Text("Open Producer Studio")}
        NexusPanel {
            SettingRow("DSP engine",if(settings.enabled)"Processing requested" else "Bypass · PCM samples unchanged by DSP",settings.enabled){change { s->s.copy(enabled=it) }}
            Text(when {
                !fresh -> if(playing)"Waiting for PCM signal" else "Play a track to activate the meters"
                meter.processing -> "Processing · "+meter.sampleRate+" Hz · "+meter.channels+" ch · "+path.inputEncoding
                quality.unprocessed -> "Unprocessed mode · app effects bypassed"
                settings.enabled -> "DSP not applied to this channel configuration"
                else -> "Bypassed · "+meter.sampleRate+" Hz · "+meter.channels+" ch"
            },color=Violet,style=MaterialTheme.typography.bodyMedium)
            Text("DSP bypass is not a hardware bit-perfect mode.",color=Muted,style=MaterialTheme.typography.bodyMedium)
        }
        SectionTitle("Signal analyzer")
        NexusPanel {
            MeterBar("Input peak",live.inputPeakDb)
            MeterBar("Output peak",live.peakDb)
            MeterBar("Output RMS",live.rmsDb)
            Text("Compressor reduction: "+db(live.reductionDb)+" · Limiter: "+db(live.limiterReductionDb),color=Muted)
            Text("Samples clamped since last processor flush: "+live.clippedSamples,color=if(live.clippedSamples>0)MaterialTheme.colorScheme.error else Muted)
            SpectrumPlot(live.spectrum)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                val labels=listOf(0,6,12,18,23)
                labels.forEach { i -> Text(live.frequencies.getOrNull(i)?.let(::hz) ?: "—",color=Muted,style=MaterialTheme.typography.labelSmall) }
            }
            Text("2048-point FFT · 24 bands · mono-summed signal · dBFS. Silence and paused playback show no live signal.",color=Muted,style=MaterialTheme.typography.bodyMedium)
        }
        AudiophilePanel(source,title,playing,settings)
        HeadphonePanel()
        SectionTitle("Gain and headroom")
        NexusPanel {
            DspSlider("Preamp",settings.preampDb,-24f..6f,db(settings.preampDb),settings.enabled){v->change { it.copy(preampDb=v) }}
            SettingRow("Automatic headroom","Attenuate estimated boost before processing",settings.autoHeadroom){change { s->s.copy(autoHeadroom=it) }}
            Text("Headroom: "+db(-settings.headroomDb)+" · Effective preamp: "+db(settings.effectiveGainDb),color=Violet)
            DspSlider("Bass enhancement",settings.bassDb,0f..12f,db(settings.bassDb),settings.enabled){v->change { it.copy(bassDb=v) }}
            Text("Low-frequency boost around 120 Hz.",color=Muted,style=MaterialTheme.typography.bodyMedium)
        }
        EqualizerPanel(settings,live.sampleRate)
        SectionTitle("Stereo image")
        NexusPanel {
            SettingRow("Mono","Sum left and right; preserve stereo channel layout",settings.mono){change { s->s.copy(mono=it) }}
            DspSlider("Stereo width",settings.width,0f..2f,number(settings.width*100,0)+"%",settings.enabled && !settings.mono){v->change { it.copy(width=v) }}
            val balance=when { settings.balance<-.01f -> "Left "+number(-settings.balance*100,0)+"%";settings.balance>.01f -> "Right "+number(settings.balance*100,0)+"%";else->"Center" }
            DspSlider("Balance",settings.balance,-1f..1f,balance,settings.enabled){v->change { it.copy(balance=v) }}
            Text("Stereo controls apply to two-channel PCM.",color=Muted,style=MaterialTheme.typography.bodyMedium)
        }
        SectionTitle("Dynamics")
        NexusPanel {
            SettingRow("Compressor","Linked peak detector with attack and release",settings.compressor){change { s->s.copy(compressor=it) }}
            val enabled=settings.enabled && settings.compressor
            DspSlider("Threshold",settings.thresholdDb,-48f..0f,db(settings.thresholdDb),enabled){v->change { it.copy(thresholdDb=v) }}
            DspSlider("Ratio",settings.ratio,1f..12f,number(settings.ratio)+":1",enabled){v->change { it.copy(ratio=v) }}
            DspSlider("Attack",settings.attackMs,1f..100f,number(settings.attackMs,0)+" ms",enabled){v->change { it.copy(attackMs=v) }}
            DspSlider("Release",settings.releaseMs,20f..1000f,number(settings.releaseMs,0)+" ms",enabled){v->change { it.copy(releaseMs=v) }}
            HorizontalDivider(color=Line)
            SettingRow("Limiter","Sample-peak ceiling; not a true-peak limiter",settings.limiter){change { s->s.copy(limiter=it) }}
            DspSlider("Ceiling",settings.ceilingDb,-12f..-.1f,db(settings.ceilingDb),settings.enabled && settings.limiter){v->change { it.copy(ceilingDb=v) }}
            if(settings.enabled && !settings.limiter) Text("Limiter disabled. Excess peaks may clip.",color=MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick={reset=true},modifier=Modifier.fillMaxWidth()){Text("Reset DSP settings")}
        Text("Settings are saved locally. Equalizer modes and custom presets are stored locally. Headphone correction profiles and precision-aware output inspection are available.",color=Muted)
    }
    if(reset) AlertDialog(onDismissRequest={reset=false},title={Text("Reset DSP?")},text={Text("Restore neutral settings and disable processing.")},
        confirmButton={TextButton(onClick={DspRuntime.update(context,DspSettings());reset=false}){Text("Reset")}},
        dismissButton={TextButton(onClick={reset=false}){Text("Cancel")}})
}

@Composable private fun DspSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,display:String,enabled:Boolean,onValue:(Float)->Unit) {
    Column {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(label,modifier=Modifier.weight(1f));Text(display,color=Violet)
        }
        Slider(value=value,onValueChange=onValue,valueRange=range,enabled=enabled,modifier=Modifier.fillMaxWidth().semantics { contentDescription=label })
    }
}

@Composable private fun MeterBar(label:String,value:Float) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,modifier=Modifier.weight(1f));Text(if(value<=-120f)"−∞ dBFS" else number(value)+" dBFS",color=Muted)
    }
    LinearProgressIndicator(progress={((value+60f)/60f).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(6.dp),
        color=if(value>=-.1f)MaterialTheme.colorScheme.error else Violet,trackColor=Raised)
}
@Composable private fun SpectrumPlot(values:List<Float>) {
    Canvas(Modifier.fillMaxWidth().height(128.dp)) {
        for(i in 0..4) {val y=size.height*i/4;drawLine(Line,Offset(0f,y),Offset(size.width,y))}
        val step=size.width/24
        for(i in 0 until 24) {
            val h=((values.getOrNull(i) ?: -120f)+90f).coerceIn(0f,90f)/90f*size.height
            if(h>0)drawRect(Violet,Offset(i*step+1,size.height-h),Size((step-2).coerceAtLeast(1f),h))
        }
    }
}
