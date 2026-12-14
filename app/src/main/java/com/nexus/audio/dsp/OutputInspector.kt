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
    private val manager=context.getSystemService(AudioManager::class.java)
    private val handler=Handler(Looper.getMainLooper())
    @Volatile private var current:WeakReference<AudioTrack>?=null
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
        return OutputDevice(d.id,d.productName.toString(),kind,d.sampleRates.toList().sorted(),d.encodings.toList(),d.channelCounts.toList().sorted(),usb(d),formats)
    }
    fun refresh() {
        val track=current?.get()
        val route=runCatching { track?.routedDevice?.let(::describe) }.getOrNull()
        val devices=runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(::describe) }.getOrDefault(emptyList())
        AudiophileRuntime.changePath{it.copy(route=route,connected=devices,
            outputRate=runCatching{track?.sampleRate ?: 0}.getOrDefault(0),
            outputChannels=runCatching{track?.channelCount ?: 0}.getOrDefault(0),
            outputEncoding=runCatching{track?.audioFormat?.let(::encodingLabel) ?: "Unknown"}.getOrDefault("Unknown"))}
    }
    override fun getAudioTrack(config:androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig,attributes:androidx.media3.common.AudioAttributes,sessionId:Int):AudioTrack {
        val track=DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config,attributes,sessionId)
        current=WeakReference(track)
        track.addOnRoutingChangedListener(AudioRouting.OnRoutingChangedListener { refresh() },handler)
        handler.post{refresh()}
        return track
    }
    fun clear(){current=null;AudiophileRuntime.clearOutput()}
}
