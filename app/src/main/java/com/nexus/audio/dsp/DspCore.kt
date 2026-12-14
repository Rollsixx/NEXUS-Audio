package com.nexus.audio.dsp

import kotlin.math.*

/** Stateful, allocation-free per-frame processor. All calls belong to the audio thread. */
internal class DspCore(private val rate:Int, private val channels:Int, private val positiveLimit:Float=32767f/32768f) {
    private var settings=DspSettings()
    private val low=FloatArray(channels)
    private val equalizer=EqProcessor(rate,channels)
    private val bassAlpha=(1-exp(-2*PI*120.0/rate)).toFloat()
    private val smooth=(1-exp(-1.0/(rate*.02))).toFloat()
    private var pre=1f; private var bass=0f; private var width=1f
    private var left=1f; private var right=1f
    private var compGain=1f; private var limitGain=1f
    private var targetPre=1f; private var targetBass=0f; private var targetWidth=1f
    private var targetLeft=1f; private var targetRight=1f
    private var threshold=1f;private var exponent=0f;private var attack=0f;private var release=0f
    private var ceiling=1f
    private val limiterRelease=(1-exp(-1.0/(rate*.08))).toFloat()
    var compressionReduction=1f;private set
    var limiterReduction=1f;private set
    var inputPeak=0f;private set
    var clipped=0L;private set
    fun configure(value:DspSettings) {
        val next=value.sanitized()
        if(next==settings) return
        if(!settings.enabled && next.enabled) { low.fill(0f); compGain=1f;limitGain=1f; equalizer.reset(next.eq,true); pre=dbGain(next.effectiveGainDb) }
        else if(!next.enabled) equalizer.reset(next.eq,false)
        else equalizer.configure(next.eq,true)
        settings=next
        targetPre=dbGain(next.effectiveGainDb)
        targetBass=dbGain(next.bassDb)-1f
        targetWidth=if(next.mono)0f else next.width
        targetLeft=1f-max(0f,next.balance); targetRight=1f+min(0f,next.balance)
        threshold=dbGain(next.thresholdDb); exponent=1f/next.ratio-1f
        attack=(1-exp(-1.0/(rate*next.attackMs/1000.0))).toFloat()
        release=(1-exp(-1.0/(rate*next.releaseMs/1000.0))).toFloat()
        ceiling=dbGain(next.ceilingDb)
    }
    fun process(frame:FloatArray) {
        inputPeak=0f
        for(i in 0 until channels) inputPeak=max(inputPeak,abs(frame[i]))
        if(!settings.enabled || channels !in 1..2) { compressionReduction=1f;limiterReduction=1f;return }
        pre+=(targetPre-pre)*smooth; bass+=(targetBass-bass)*smooth
        width+=(targetWidth-width)*smooth;left+=(targetLeft-left)*smooth;right+=(targetRight-right)*smooth
        for(i in 0 until channels) {
            val x=frame[i]*pre
            low[i]+=bassAlpha*(x-low[i])
            frame[i]=x+bass*low[i]
        }
        equalizer.process(frame)
        if(channels==2) {
            val mid=(frame[0]+frame[1])*.5f
            val side=(frame[0]-frame[1])*.5f*width
            frame[0]=(mid+side)*left;frame[1]=(mid-side)*right
        }
        var peak=0f
        for(i in 0 until channels) peak=max(peak,abs(frame[i]))
        val target=if(settings.compressor && peak>threshold) (peak/threshold).pow(exponent) else 1f
        compGain+=(target-compGain)*if(target<compGain)attack else release
        if(!settings.compressor)compGain=1f
        peak*=compGain
        val required=if(settings.limiter && peak>ceiling)ceiling/peak else 1f
        // Instantaneous attack; linked sample-peak limiter, not a lookahead true-peak limiter.
        limitGain=if(required<limitGain)required else min(required,limitGain+(1-limitGain)*limiterRelease)
        if(!settings.limiter)limitGain=1f
        compressionReduction=compGain;limiterReduction=limitGain
        for(i in 0 until channels) {
            val x=frame[i]*compGain*limitGain
            if(x>positiveLimit || x< -1f)clipped++
            frame[i]=x.coerceIn(-1f,positiveLimit)
        }
    }
    fun reductionDb():Float=if(settings.enabled && settings.compressor) -levelDb(compGain) else 0f
    fun limiterDb():Float=if(settings.enabled && settings.limiter) -levelDb(limitGain) else 0f
}
