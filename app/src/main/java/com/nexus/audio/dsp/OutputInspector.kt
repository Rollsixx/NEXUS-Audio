package com.nexus.audio.dsp

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.media.AudioRouting
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.lang.ref.WeakReference

@OptIn(UnstableApi::class)
internal fun encodingLabel(value:Int):String = when(value){
    C.ENCODING_PCM_16BIT->"16-bit PCM"
    C.ENCODING_PCM_24BIT->"24-bit packed PCM"
    C.ENCODING_PCM_32BIT->"32-bit integer PCM"
    C.ENCODING_PCM_FLOAT->"32-bit float PCM"
    C.ENCODING_PCM_8BIT->"8-bit PCM"
    else->"Encoding "+value
}
@OptIn(UnstableApi::class)
internal class OutputInspector(private val context:Context):DefaultAudioSink.AudioTrackProvider {
    private val manager=requireNotNull(context.getSystemService(AudioManager::class.java))
    private val handler=Handler(Looper.getMainLooper())
    @Volatile private var current:WeakReference<AudioTrack>?=null
    private val routeListener=AudioRouting.OnRoutingChangedListener { if(it===current?.get())refresh() }
    @Synchronized private fun detachTrack(){
        current?.get()?.let{track->runCatching{track.removeOnRoutingChangedListener(routeListener)}}
        current=null
    }
    @Volatile private var preference:Pair<android.media.AudioAttributes,AudioDeviceInfo>?=null
    @Synchronized private fun clearPreference(){
        if(Build.VERSION.SDK_INT>=34)preference?.let{(a,d)->runCatching{manager.clearPreferredMixerAttributes(a,d)}}
        preference=null
        AudiophileRuntime.changePath{it.copy(bitPerfectRequested=false,bitPerfectAccepted=false)}
    }
    @Synchronized private fun request(config:androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig,attributes:android.media.AudioAttributes) {
        clearPreference()
        if(Build.VERSION.SDK_INT<34 || !AudiophileRuntime.settings.value.unprocessed || config.offload || config.tunneling)return
        val path=AudiophileRuntime.path.value
        // Only ask for an exact known PCM16 configuration. Float conversion and
        // gapless precision fallback cannot establish source-bit equality.
        if(config.encoding!=C.ENCODING_PCM_16BIT || path.inputEncoding!="16-bit PCM" || path.inputRate!=config.sampleRate)return
        runCatching {
            val device=manager.getAudioDevicesForAttributes(attributes).singleOrNull()?.takeIf(::usb) ?: return@runCatching
            val match=manager.getSupportedMixerAttributes(device).firstOrNull{
                it.mixerBehavior==AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate==config.sampleRate && it.format.encoding==config.encoding && it.format.channelMask==config.channelConfig
            } ?: return@runCatching
            val accepted=manager.setPreferredMixerAttributes(attributes,device,match)
            if(accepted)preference=attributes to device
            AudiophileRuntime.changePath{it.copy(bitPerfectRequested=true,bitPerfectAccepted=accepted)}
        }
    }
    private fun usb(d:AudioDeviceInfo)=d.type in listOf(AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_ACCESSORY)
    private fun describe(d:AudioDeviceInfo):OutputDevice {
        val kind=when(d.type){
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER->"Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE->"Earpiece"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,AudioDeviceInfo.TYPE_WIRED_HEADSET->"Wired"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLUETOOTH_SCO->"Bluetooth"
            AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_ACCESSORY->"USB audio"
            AudioDeviceInfo.TYPE_HDMI,AudioDeviceInfo.TYPE_HDMI_ARC->"HDMI"
            else->if(Build.VERSION.SDK_INT>=31 && d.type in listOf(AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_SPEAKER))"Bluetooth LE" else "Other output"
        }
        val formats=if(Build.VERSION.SDK_INT>=34 && usb(d))runCatching {
            manager.getSupportedMixerAttributes(d).filter { it.mixerBehavior==AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }.map {
                it.format.sampleRate.toString()+" Hz · "+encodingLabel(it.format.encoding)+" · "+it.format.channelCount+" ch"
            }.distinct()
        }.getOrDefault(emptyList()) else emptyList()
        return OutputDevice(d.id,d.productName.toString(),kind,d.sampleRates.toList().sorted(),d.encodings.toList(),d.channelCounts.toList().sorted(),usb(d),formats,kind+":"+d.productName+":"+d.address)
    }
    fun refresh() {
        if(!AudiophileRuntime.settings.value.unprocessed && preference!=null)clearPreference()
        val track=current?.get()
        val route=runCatching { track?.routedDevice?.let(::describe) }.getOrNull()
        val devices=runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(::describe) }.getOrDefault(emptyList())
        AudiophileRuntime.changePath{it.copy(route=route,connected=devices,
            outputRate=runCatching{track?.sampleRate ?: 0}.getOrDefault(0),
            outputChannels=runCatching{track?.channelCount ?: 0}.getOrDefault(0),
            outputEncoding=runCatching{track?.audioFormat?.let(::encodingLabel) ?: "Unknown"}.getOrDefault("Unknown"),
            bitPerfectAccepted=it.bitPerfectAccepted && (route==null || preference?.second?.id==route.id))}
    }
    @Synchronized override fun getAudioTrack(config:androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig,attributes:androidx.media3.common.AudioAttributes,sessionId:Int):AudioTrack {
        detachTrack()
        request(config,attributes.audioAttributesV21.audioAttributes)
        val track=try { DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config,attributes,sessionId) }
        catch(e:Exception){clearPreference();throw e}
        current=WeakReference(track)
        track.addOnRoutingChangedListener(routeListener,handler)
        handler.post{refresh()}
        return track
    }
    @Synchronized fun clear(){clearPreference();detachTrack();AudiophileRuntime.clearOutput()}
}
