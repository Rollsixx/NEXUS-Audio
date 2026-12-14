package com.nexus.audio.dsp

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The UI and playback service run in the same process. Settings snapshots are immutable. */
object DspRuntime {
    private val mutable=MutableStateFlow(DspSettings())
    val settings=mutable.asStateFlow()
    private val meterState=MutableStateFlow(DspMeter())
    val meters=meterState.asStateFlow()
    @Volatile internal var labVisible=false
    @Volatile internal var foreground=false
    internal val analyze: Boolean get() = labVisible && foreground
    private var initialized=false
    @Synchronized fun initialize(context:Context) {
        if(initialized)return
        val p=context.getSharedPreferences("nexus_dsp",Context.MODE_PRIVATE)
        mutable.value=DspSettings(
            enabled=p.getBoolean("enabled",false),preampDb=p.getFloat("preamp",0f),
            autoHeadroom=p.getBoolean("headroom",true),bassDb=p.getFloat("bass",0f),
            width=p.getFloat("width",1f),balance=p.getFloat("balance",0f),mono=p.getBoolean("mono",false),
            compressor=p.getBoolean("compressor",false),thresholdDb=p.getFloat("threshold",-18f),
            ratio=p.getFloat("ratio",3f),attackMs=p.getFloat("attack",15f),releaseMs=p.getFloat("release",150f),
            limiter=p.getBoolean("limiter",true),ceilingDb=p.getFloat("ceiling",-1f),
            eq=runCatching { EqJson.decode(org.json.JSONObject(p.getString("eq","{}") ?: "{}")) }.getOrDefault(EqSettings())).sanitized()
        initialized=true
    }
    @Synchronized fun update(context:Context,value:DspSettings) {
        initialize(context)
        val s=value.sanitized()
        mutable.value=s
        context.getSharedPreferences("nexus_dsp",Context.MODE_PRIVATE).edit()
            .putBoolean("enabled",s.enabled).putFloat("preamp",s.preampDb).putBoolean("headroom",s.autoHeadroom)
            .putFloat("bass",s.bassDb).putFloat("width",s.width).putFloat("balance",s.balance).putBoolean("mono",s.mono)
            .putBoolean("compressor",s.compressor).putFloat("threshold",s.thresholdDb).putFloat("ratio",s.ratio)
            .putFloat("attack",s.attackMs).putFloat("release",s.releaseMs)
            .putBoolean("limiter",s.limiter).putFloat("ceiling",s.ceilingDb).putString("eq",EqJson.encode(s.eq).toString()).apply()
    }
    internal fun publish(value:DspMeter){meterState.value=value}
    internal fun clearMeters(){meterState.value=DspMeter()}
}
