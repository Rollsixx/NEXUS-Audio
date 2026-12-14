package com.nexus.audio.dsp

import kotlin.math.*

enum class ReplayGainMode(val label:String){ OFF("Off"), TRACK("Track"), ALBUM("Album") }
data class AudiophileSettings(val unprocessed:Boolean=false,val replayGain:ReplayGainMode=ReplayGainMode.OFF,
    val replayPreampDb:Float=0f,val preventClipping:Boolean=true,val dither:Boolean=false){
    fun sanitized()=copy(replayPreampDb=if(replayPreampDb.isFinite())replayPreampDb.coerceIn(-15f,6f) else 0f)
}
data class ReplayTags(val trackGain:Float?=null,val albumGain:Float?=null,val trackPeak:Float?=null,val albumPeak:Float?=null){
    fun gain(settings:AudiophileSettings):Float {
        if(settings.unprocessed || settings.replayGain==ReplayGainMode.OFF)return 0f
        val album=settings.replayGain==ReplayGainMode.ALBUM && albumGain!=null
        val gain=(if(album)albumGain else trackGain) ?: return 0f
        val peak=if(album)albumPeak else trackPeak
        val wanted=(gain+settings.replayPreampDb).coerceIn(-40f,24f)
        return if(settings.preventClipping && peak!=null && peak>0f)min(wanted,-20f*log10(peak)) else wanted
    }
    companion object {
        fun parse(values:Map<String,String>):ReplayTags {
            val normalized=values.mapKeys { it.key.trim().uppercase(java.util.Locale.ROOT) }
            fun gain(key:String)=normalized[key]?.trim()?.removeSuffix(" dB")?.removeSuffix(" dBFS")?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() && it in -60f..60f }
            fun peak(key:String)=normalized[key]?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() && it>0f && it<=100f }
            return ReplayTags(gain("REPLAYGAIN_TRACK_GAIN"),gain("REPLAYGAIN_ALBUM_GAIN"),peak("REPLAYGAIN_TRACK_PEAK"),peak("REPLAYGAIN_ALBUM_PEAK"))
        }
    }
}
internal class PcmQuantizer(private var seed:Int=0x452fc19) {
    private fun uniform():Double {
        var x=seed;x=x xor (x shl 13);x=x xor (x ushr 17);x=x xor (x shl 5);seed=x
        return (x.toLong() and 0xffffffffL)/4294967296.0
    }
    fun quantize(sample:Float,bits:Int,dither:Boolean):Long {
        require(bits in 16..32)
        val scale=(1L shl (bits-1)).toDouble()
        val noise=if(dither)uniform()-uniform() else 0.0
        val x=if(sample.isFinite())sample.toDouble() else 0.0
        return (x*scale+noise).roundToLong().coerceIn(-scale.toLong(),scale.toLong()-1)
    }
}
