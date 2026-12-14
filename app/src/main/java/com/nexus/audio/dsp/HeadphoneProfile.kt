package com.nexus.audio.dsp

import kotlin.math.*

data class ImpulseResponse(val rate:Int,val left:List<Float>,val right:List<Float> = left) {
    init {
        require(rate in 8000..192000 && left.size in 1..512 && right.size in 1..512)
        require((left+right).all { it.isFinite() && abs(it)<=4f })
        require(left.any { it!=0f } && right.any { it!=0f })
    }
    val bound:Double get()=max(left.sumOf { abs(it.toDouble()) },right.sumOf { abs(it.toDouble()) })
}
data class HeadphoneProfile(val id:String,val name:String,val bands:List<EqBand> = emptyList(),
    val preampDb:Float=0f,val impulse:ImpulseResponse?=null) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length<=80 && bands.size<=16)
        require(preampDb.isFinite() && preampDb in -40f..6f)
        require(bands.all { it==it.sanitized() })
    }
    fun headroom(rate:Int):Float {
        val boost=bands.filter { it.frequency<rate*.5 }.sumOf { it.maximumBoostDb().toDouble() }
        val fir=impulse?.takeIf { it.rate==rate }?.bound ?: 1.0
        return max(0.0,preampDb+boost+20*log10(max(1.0,fir))).toFloat()
    }
}
data class HeadphoneState(val enabled:Boolean=false,val automatic:Boolean=false,val headroom:Boolean=true,
    val selected:String?=null,val profiles:List<HeadphoneProfile> = emptyList(),val bindings:Map<String,String> = emptyMap()) {
    fun resolve(route:String?):HeadphoneProfile? {
        if(!enabled)return null
        val id=if(automatic)route?.let(bindings::get) else selected
        return profiles.firstOrNull { it.id==id }
    }
}
internal object AutoEqText {
    private val number="""[+-]?(?:\d+(?:\.\d*)?|\.\d+)"""
    private val pre=Regex("""^Preamp:\s*($number)\s*dB\s*$""",RegexOption.IGNORE_CASE)
    private val filter=Regex("""^Filter\s+\d+:\s*(ON|OFF)\s+(PK|LSC|HSC|LS|HS|LP|HP|NO|NOTCH)\s+Fc\s+($number)\s+Hz(?:\s+Gain\s+($number)\s+dB)?(?:\s+Q\s+($number))?\s*$""",RegexOption.IGNORE_CASE)
    fun parse(raw:String,id:String,name:String):HeadphoneProfile {
        var gain=0f
        val bands=mutableListOf<EqBand>()
        for(line in raw.removePrefix("\uFEFF").lineSequence()){
            val s=line.trim()
            if(s.isEmpty() || s.startsWith("#") || s.startsWith(";"))continue
            val p=pre.matchEntire(s)
            if(p!=null){gain=p.groupValues[1].toFloat();continue}
            val m=filter.matchEntire(s) ?: error("Unsupported AutoEQ line: "+s.take(100))
            val type=when(m.groupValues[2].uppercase(java.util.Locale.ROOT)){
                "PK"->FilterType.PEAK;"LS","LSC"->FilterType.LOW_SHELF;"HS","HSC"->FilterType.HIGH_SHELF
                "LP"->FilterType.LOW_PASS;"HP"->FilterType.HIGH_PASS;else->FilterType.NOTCH
            }
            val g=m.groupValues[4].toFloatOrNull()
            val q=m.groupValues[5].toFloatOrNull()
            if(type in listOf(FilterType.PEAK,FilterType.LOW_SHELF,FilterType.HIGH_SHELF))require(g!=null){"Filter gain missing"}
            if(type==FilterType.PEAK || type==FilterType.LOW_PASS || type==FilterType.HIGH_PASS || type==FilterType.NOTCH)require(q!=null){"Filter Q missing"}
            // Existing shelf engine supports monotonic S=1 only.
            if(type==FilterType.LOW_SHELF || type==FilterType.HIGH_SHELF)require(q==null || abs(q-.7071f)<.005f){"Unsupported shelf Q"}
            val band=EqBand(type,m.groupValues[3].toFloat(),g ?: 0f,q ?: .7071f,m.groupValues[1].equals("ON",true))
            require(band==band.sanitized()){"Filter parameters outside supported ranges"}
            bands.add(band);require(bands.size<=16){"Maximum 16 filters"}
        }
        require(bands.isNotEmpty()){"No supported filters"}
        return HeadphoneProfile(id,name,bands,gain)
    }
}
internal class FirFilter(private val ir:ImpulseResponse,channels:Int) {
    private val taps=Array(channels){i->(if(i==1)ir.right else ir.left).toFloatArray()}
    private val history=Array(channels){FloatArray(taps[it].size*2)}
    private val cursor=IntArray(channels)
    fun process(channel:Int,sample:Float):Float {
        val h=history[channel];val t=taps[channel];val p=cursor[channel]
        h[p]=sample;h[p+t.size]=sample
        val end=p+t.size;var out=0.0
        for(i in t.indices)out+=t[i].toDouble()*h[end-i]
        cursor[channel]=if(p+1==t.size)0 else p+1
        return out.toFloat()
    }
}
internal class HeadphoneProcessor(private val rate:Int,private val channels:Int) {
    private var active:HeadphoneProfile?=null
    private var auto=true
    private var bank=FilterBank(emptyList(),rate,channels)
    private var fir:FirFilter?=null
    private var gain=1f
    private var ramp=0
    val supported get()=channels in 1..2
    fun configure(profile:HeadphoneProfile?,headroom:Boolean) {
        val next=profile.takeIf { supported }
        if(next==active && headroom==auto)return
        active=next;auto=headroom
        bank=FilterBank(next?.bands.orEmpty(),rate,channels)
        fir=next?.impulse?.takeIf { it.rate==rate }?.let { FirFilter(it,channels) }
        gain=dbGain((next?.preampDb ?: 0f)-(if(headroom)next?.headroom(rate) ?: 0f else 0f))
        ramp=0
    }
    fun process(frame:FloatArray) {
        if(active==null)return
        // Fade corrected signal in from attenuated dry signal to avoid abrupt boost.
        val mix=(ramp.toFloat()/max(1,rate/50)).coerceIn(0f,1f)
        for(i in frame.indices){
            val x=frame[i]*gain
            val y=bank.process(i,x)
            val z=fir?.process(i,y) ?: y
            frame[i]=x*(1-mix)+z*mix
        }
        if(ramp<rate/50)ramp++
    }
}
