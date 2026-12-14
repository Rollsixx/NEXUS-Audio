package com.nexus.audio.studio

import com.nexus.audio.dsp.EqBand
import com.nexus.audio.dsp.FilterBank
import com.nexus.audio.dsp.FilterType
import kotlin.math.*

data class StudioReport(val seconds:Double,val rate:Int,val channels:Int,val rms:Double,val peak:Double,
    val truePeakEstimate:Double,val loudnessEstimate:Double?,val correlation:Double?,val monoLossDb:Double?,
    val waveform:List<Float>)
internal fun db(x:Double)=20*log10(max(1e-9,x))
internal fun gatedLoudness(blocks:List<Double>):Double? {
    fun loud(p:Double)=-.691+10*log10(max(1e-18,p))
    val absolute=blocks.filter{loud(it)>=-70}
    if(absolute.isEmpty())return null
    val threshold=loud(absolute.average())-10
    val gated=absolute.filter{loud(it)>=threshold}
    return gated.takeIf{it.isNotEmpty()}?.average()?.let(::loud)
}
/** Four-times cubic interpolation, an estimate rather than an ITU true-peak filter. */
internal fun cubic(a:Double,b:Double,c:Double,d:Double,t:Double):Double =
    b+.5*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)))
internal class StudioAccumulator(private val rate:Int,private val channels:Int){
    private val weights=FilterBank(listOf(EqBand(FilterType.HIGH_SHELF,1681.97f,4f),EqBand(FilterType.HIGH_PASS,38.14f,q=.5003f)),rate,channels)
    private val block=DoubleArray(4)
    private val blocks=mutableListOf<Double>()
    private val hop=(rate/10).coerceAtLeast(1)
    private var frames=0L;private var hopSum=0.0;private var hopFrames=0;private var hops=0
    private var total=0.0;private var peak=0.0;private var truePeak=0.0
    private var ll=0.0;private var rr=0.0;private var lr=0.0;private var mono=0.0
    private val history=Array(channels){DoubleArray(4)}
    private val waveform=mutableListOf<Float>();private var binPeak=0.0
    private val binFrames=(rate/2).coerceAtLeast(1)
    fun add(frame:FloatArray){
        var weighted=0.0
        for(c in 0 until channels){
            val x=frame[c].toDouble().takeIf{it.isFinite()} ?: 0.0
            total+=x*x;peak=max(peak,abs(x));truePeak=max(truePeak,abs(x));binPeak=max(binPeak,abs(x))
            val h=history[c];h[0]=h[1];h[1]=h[2];h[2]=h[3];h[3]=x
            if(frames>=3)for(i in 1..3)truePeak=max(truePeak,abs(cubic(h[0],h[1],h[2],h[3],i*.25)))
            if(channels<=2){val y=weights.process(c,x.toFloat()).toDouble();weighted+=y*y}
        }
        if(channels==2){val l=frame[0].toDouble().takeIf{it.isFinite()} ?: 0.0;val r=frame[1].toDouble().takeIf{it.isFinite()} ?: 0.0
            ll+=l*l;rr+=r*r;lr+=l*r;mono+=(l+r)*(l+r)*.25}
        frames++;hopSum+=weighted;hopFrames++
        if(hopFrames>=hop){
            block[hops%4]=hopSum/hopFrames;hops++;hopSum=0.0;hopFrames=0
            if(hops>=4 && channels<=2)blocks.add(block.average())
        }
        if(frames%binFrames==0L){waveform.add(binPeak.toFloat());binPeak=0.0}
    }
    fun finish():StudioReport {
        require(frames>0)
        val corr=if(channels==2 && ll*rr>1e-18)(lr/sqrt(ll*rr)).coerceIn(-1.0,1.0) else null
        val loss=if(channels==2 && ll+rr>1e-18)10*log10(max(1e-18,mono/((ll+rr)*.5))) else null
        return StudioReport(frames.toDouble()/rate,rate,channels,db(sqrt(total/(frames*channels))),db(peak),db(truePeak),
            gatedLoudness(blocks),corr,loss,waveform.toList()+if(frames%binFrames!=0L)listOf(binPeak.toFloat()) else emptyList())
    }
}
