package com.nexus.audio.ui

import android.os.Debug
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexus.audio.performance.PerformanceRuntime
import com.nexus.audio.library.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable fun PerformanceScreen(back:()->Unit){
    var snapshot by remember{mutableStateOf(PerformanceRuntime.snapshot())}
    var pss by remember{mutableLongStateOf(0)}
    var heap by remember{mutableLongStateOf(0)}
    var artwork by remember{mutableIntStateOf(0)}
    LaunchedEffect(Unit){
        while(true){
            if(com.nexus.audio.dsp.DspRuntime.foreground){
                snapshot=PerformanceRuntime.snapshot()
                pss=withContext(Dispatchers.IO){Debug.getPss()}
                val runtime=Runtime.getRuntime()
                heap=runtime.totalMemory()-runtime.freeMemory()
                artwork=ArtworkLoader.bytes()
            }
            delay(2000)
        }
    }
    fun mib(bytes:Long)=String.format(Locale.US,"%.1f MiB",bytes/1048576.0)
    fun percent(ratio:Double)=String.format(Locale.US,"%.1f%%",ratio*100)
    BackHandler(onBack=back)
    ScreenColumn{
        TextButton(onClick=back){Text("‹ Settings")}
        PageHeader("LOCAL DIAGNOSTICS","Performance","Observed process metrics, refreshed every two seconds while this screen is open.")
        SectionTitle("Startup and memory")
        NexusPanel{
            Text("Activity creation to first pre-draw: "+if(snapshot.startupMs<0)"Not measured" else "${snapshot.startupMs} ms")
            Text("Process PSS: "+mib(pss*1024))
            Text("Java heap used: "+mib(heap))
            Text("Artwork cache: "+mib(artwork.toLong()))
            Text("PSS is proportional process memory, not total device RAM. Startup excludes work before Activity creation.",color=Muted)
        }
        SectionTitle("Audio processing")
        NexusPanel{
            Text("Media3 audio underrun events: ${snapshot.underruns}",color=Violet)
            Text("Last reported feed gap: "+if(snapshot.underruns==0L)"None" else "${snapshot.lastUnderrunGapMs} ms")
            Text("Processed PCM buffers: ${snapshot.processedBuffers}")
            Text("Mean processing/audio duration: "+if(snapshot.audioNs>0)percent(snapshot.processingNs.toDouble()/snapshot.audioNs) else "Not measured")
            Text("Worst buffer ratio: "+if(snapshot.processedBuffers>0)percent(snapshot.worstRatioPermille/1000.0) else "Not measured")
            Text("Timing includes wrapper buffer processing and active analyzers, excludes downstream AudioTrack writes. Bypassed buffers are not timed. Ratios are not CPU utilization or proof of glitch-free playback.",color=Muted)
        }
        Text("Counters are process-local and reset on a fresh process launch. No telemetry is sent or saved.",color=Muted)
    }
}
