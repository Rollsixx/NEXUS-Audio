package com.nexus.audio.studio

import com.nexus.audio.dsp.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

enum class MonitorMode(val label:String){STEREO("Stereo"),MONO("Mono"),MID("Mid"),SIDE("Side"),LEFT("Left"),RIGHT("Right")}
enum class Isolation(val label:String){OFF("Full range"),LOW("Below 250 Hz"),MID("250 Hz–2 kHz"),HIGH("Above 2 kHz")}
data class MonitorSettings(val mode:MonitorMode=MonitorMode.STEREO,val isolation:Isolation=Isolation.OFF){
    val active get()=mode!=MonitorMode.STEREO || isolation!=Isolation.OFF
}
data class LoopRegion(val itemId:String,val start:Long,val end:Long){
    init{require(itemId.isNotBlank() && start>=0 && end-start>=500)}
    fun shouldSeek(id:String?,position:Long)=id==itemId && position>=end
}
data class ScopePoint(val left:Float,val right:Float)
data class StudioLive(val rms:Double=-180.0,val correlation:Double?=null,val points:List<ScopePoint> = emptyList(),val timestamp:Long=0)
object StudioRuntime{
    private val monitorState=MutableStateFlow(MonitorSettings())
    val monitor=monitorState.asStateFlow()
    private val loopState=MutableStateFlow<LoopRegion?>(null)
    val loop=loopState.asStateFlow()
    private val liveState=MutableStateFlow(StudioLive())
    val live=liveState.asStateFlow()
    @Volatile var visible=false
    fun setMonitor(value:MonitorSettings){monitorState.value=value}
    fun setLoop(value:LoopRegion?){loopState.value=value}
    internal fun publish(value:StudioLive){liveState.value=value}
    fun clearLive(){liveState.value=StudioLive()}
    fun leave(){visible=false;setMonitor(MonitorSettings());setLoop(null);clearLive()}
}
internal class MonitorProcessor(private val rate:Int,private val channels:Int){
    private var settings=MonitorSettings()
    private var bank=FilterBank(emptyList(),rate,channels)
    fun configure(next:MonitorSettings){
        if(next==settings)return
        settings=next
        val filters=when(next.isolation){
            Isolation.OFF->emptyList()
            Isolation.LOW->listOf(EqBand(FilterType.LOW_PASS,250f,q=.7071f))
            Isolation.MID->listOf(EqBand(FilterType.HIGH_PASS,250f,q=.7071f),EqBand(FilterType.LOW_PASS,2000f,q=.7071f))
            Isolation.HIGH->listOf(EqBand(FilterType.HIGH_PASS,2000f,q=.7071f))
        }
        bank=FilterBank(filters,rate,channels)
    }
    fun process(frame:FloatArray){
        if(!settings.active)return
        if(channels==2){
            val l=frame[0];val r=frame[1]
            val mid=(l+r)*.5f;val side=(l-r)*.5f
            when(settings.mode){
                MonitorMode.STEREO->Unit
                MonitorMode.MONO,MonitorMode.MID->{frame[0]=mid;frame[1]=mid}
                MonitorMode.SIDE->{frame[0]=side;frame[1]=-side}
                MonitorMode.LEFT->{frame[0]=l;frame[1]=l}
                MonitorMode.RIGHT->{frame[0]=r;frame[1]=r}
            }
        }
        if(settings.isolation!=Isolation.OFF)for(i in 0 until channels)frame[i]=bank.process(i,frame[i])
    }
}
internal class LiveScope(private val channels:Int,rate:Int){
    init { require(channels in 1..8 && rate>0) { "Invalid scope PCM format" } }
    private val step=(rate/2000).coerceAtLeast(1)
    private val left=FloatArray(256);private val right=FloatArray(256)
    private var count=0L;private var sum=0.0;private var ll=0.0;private var rr=0.0;private var lr=0.0
    private var cursor=0;private var filled=0
    fun add(frame:FloatArray){
        for(x in frame)sum+=x.toDouble()*x
        if(channels==2){
            val l=frame[0];val r=frame[1];ll+=l.toDouble()*l;rr+=r.toDouble()*r;lr+=l.toDouble()*r
            if(count%step==0L){left[cursor]=l;right[cursor]=r;cursor=(cursor+1)%left.size;filled=min(left.size,filled+1)}
        }
        count++
    }
    fun snapshot(now:Long):StudioLive{
        val value=StudioLive(if(count>0)db(sqrt(sum/(count*channels))) else -180.0,
            if(channels==2 && ll*rr>1e-18)(lr/sqrt(ll*rr)).coerceIn(-1.0,1.0) else null,
            List(filled){i->val k=(cursor-filled+i+left.size)%left.size;ScopePoint(left[k],right[k])},now)
        count=0;sum=0.0;ll=0.0;rr=0.0;lr=0.0
        return value
    }
}
