package com.nexus.audio.dsp

import kotlin.math.*

enum class EqMode(val label:String) { GRAPHIC_10("10-band"), GRAPHIC_31("31-band"), PARAMETRIC("Parametric") }
enum class FilterType(val label:String) { PEAK("Peaking"), LOW_SHELF("Low shelf"), HIGH_SHELF("High shelf"), LOW_PASS("Low pass"), HIGH_PASS("High pass"), NOTCH("Notch") }
data class EqBand(val type:FilterType=FilterType.PEAK,val frequency:Float=1000f,val gainDb:Float=0f,val q:Float=1f,val enabled:Boolean=true) {
    fun sanitized()=copy(frequency=frequency.safe(20f,20000f,1000f),gainDb=gainDb.safe(-15f,15f,0f),q=q.safe(.1f,10f,1f))
    val usesGain get()=type==FilterType.PEAK || type==FilterType.LOW_SHELF || type==FilterType.HIGH_SHELF
    val usesQ get()=type!=FilterType.LOW_SHELF && type!=FilterType.HIGH_SHELF
    val effective get()=enabled && (!usesGain || abs(gainDb)>.0001f)
    // For RBJ peaking and monotonic shelves the maximum boost is gain.
    // Resonant low/high-pass sections can also exceed unity.
    fun maximumBoostDb():Float {
        if(!effective)return 0f
        if(usesGain)return max(0f,gainDb)
        if(type==FilterType.NOTCH || q<=sqrt(.5f))return 0f
        val peak=q/sqrt(1f-1f/(4f*q*q))
        return max(0f,20f*log10(peak))
    }
}
private fun Float.safe(min:Float,max:Float,fallback:Float)=if(isFinite())coerceIn(min,max) else fallback
private val centers10=listOf(31.5f,63f,125f,250f,500f,1000f,2000f,4000f,8000f,16000f)
private val centers31=listOf(20f,25f,31.5f,40f,50f,63f,80f,100f,125f,160f,200f,250f,315f,400f,500f,630f,800f,1000f,1250f,1600f,2000f,2500f,3150f,4000f,5000f,6300f,8000f,10000f,12500f,16000f,20000f)
fun graphicDefaults(mode:EqMode):List<EqBand> =
    (if(mode==EqMode.GRAPHIC_31)centers31 else centers10).map {
        EqBand(frequency=it,q=if(mode==EqMode.GRAPHIC_31)4.318f else 1.414f)
    }
data class EqSettings(val enabled:Boolean=false,val mode:EqMode=EqMode.GRAPHIC_10,
    val graphic10:List<EqBand> = graphicDefaults(EqMode.GRAPHIC_10),
    val graphic31:List<EqBand> = graphicDefaults(EqMode.GRAPHIC_31),
    val parametric:List<EqBand> = listOf(EqBand(frequency=80f),EqBand(frequency=250f),EqBand(frequency=1000f),EqBand(frequency=4000f),EqBand(frequency=12000f))) {
    val bands:List<EqBand> get()=when(mode){EqMode.GRAPHIC_10->graphic10;EqMode.GRAPHIC_31->graphic31;EqMode.PARAMETRIC->parametric}
    fun withBands(value:List<EqBand>)=when(mode){
        EqMode.GRAPHIC_10->copy(graphic10=value)
        EqMode.GRAPHIC_31->copy(graphic31=value)
        EqMode.PARAMETRIC->copy(parametric=value)
    }
    fun sanitized():EqSettings {
        fun graphic(mode:EqMode,source:List<EqBand>)=graphicDefaults(mode).mapIndexed { i,b ->
            source.getOrNull(i)?.sanitized()?.let { b.copy(gainDb=it.gainDb,enabled=it.enabled) } ?: b
        }
        return copy(graphic10=graphic(EqMode.GRAPHIC_10,graphic10),graphic31=graphic(EqMode.GRAPHIC_31,graphic31),
            parametric=parametric.take(16).map { it.sanitized() })
    }
    val boostBoundDb:Float get()=if(enabled)bands.sumOf { it.maximumBoostDb().toDouble() }.toFloat() else 0f
}
