package com.nexus.audio.dsp

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OutputDevice(val id:Int,val name:String,val kind:String,val rates:List<Int>,val encodings:List<Int>,val channels:List<Int>,val usb:Boolean,val bitPerfectFormats:List<String> = emptyList(),val profileKey:String = kind+":"+name)
data class SignalPath(val inputRate:Int=0,val inputChannels:Int=0,val inputEncoding:String="Unknown",
    val outputRate:Int=0,val outputEncoding:String="Unknown",val route:OutputDevice?=null,
    val connected:List<OutputDevice> = emptyList(),val gaplessTrim:Boolean=false,val bitPerfectRequested:Boolean=false,
    val bitPerfectAccepted:Boolean=false,val outputChannels:Int=0)
object AudiophileRuntime {
    private val mutable=MutableStateFlow(AudiophileSettings())
    val settings=mutable.asStateFlow()
    private val tagsState=MutableStateFlow(ReplayTags())
    val tags=tagsState.asStateFlow()
    private val pathState=MutableStateFlow(SignalPath())
    val path=pathState.asStateFlow()
    private var initialized=false
    @Synchronized fun initialize(context:Context) {
        if(initialized)return
        val p=context.getSharedPreferences("nexus_audiophile",Context.MODE_PRIVATE)
        mutable.value=AudiophileSettings(p.getBoolean("unprocessed",false),
            runCatching{ReplayGainMode.valueOf(p.getString("replay","OFF") ?: "OFF")}.getOrDefault(ReplayGainMode.OFF),
            p.getFloat("preamp",0f),p.getBoolean("prevent_clipping",true),p.getBoolean("dither",false)).sanitized()
        initialized=true
    }
    @Synchronized fun update(context:Context,value:AudiophileSettings) {
        initialize(context)
        val s=value.sanitized();mutable.value=s
        context.getSharedPreferences("nexus_audiophile",Context.MODE_PRIVATE).edit()
            .putBoolean("unprocessed",s.unprocessed).putString("replay",s.replayGain.name)
            .putFloat("preamp",s.replayPreampDb).putBoolean("prevent_clipping",s.preventClipping)
            .putBoolean("dither",s.dither).apply()
    }
    internal fun setTags(value:ReplayTags){tagsState.value=value}
    @Synchronized internal fun changePath(transform:(SignalPath)->SignalPath){pathState.value=transform(pathState.value)}
    internal fun clearInput(){changePath{it.copy(inputRate=0,inputChannels=0,inputEncoding="Unknown",gaplessTrim=false)}}
    internal fun clearOutput(){changePath{it.copy(outputRate=0,outputEncoding="Unknown",outputChannels=0,route=null,bitPerfectRequested=false,bitPerfectAccepted=false)}}
}
