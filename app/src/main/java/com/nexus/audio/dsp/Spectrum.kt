package com.nexus.audio.dsp

import kotlin.math.*

/** Hann-windowed radix-2 FFT, 24 logarithmic bands, peak-bin amplitude in dBFS. */
internal class Spectrum(private val rate:Int, private val n:Int=2048) {
    private val plan=FftPlan(n)
    private val ring=DoubleArray(n);private val re=DoubleArray(n);private val im=DoubleArray(n)
    private val window=DoubleArray(n){.5-.5*cos(2*PI*it/(n-1))}
    private var cursor=0;private var count=0
    private val maxHz=min(20000.0,rate/2.0)
    private val edges=DoubleArray(25){ 30.0*(maxHz/30.0).pow(it/24.0) }
    val frequencies=List(24){sqrt(edges[it]*edges[it+1]).toFloat()}
    fun add(sample:Float){ring[cursor]=sample.toDouble();cursor=(cursor+1)%n;count=min(n,count+1)}
    fun analyze():List<Float> {
        if(count<n)return List(24){-120f}
        for(i in 0 until n){re[i]=ring[(cursor+i)%n]*window[i];im[i]=0.0}
        plan.transform(re,im)
        return List(24){band ->
            val first=ceil(edges[band]*n/rate).toInt().coerceIn(1,n/2)
            val last=(ceil(edges[band+1]*n/rate).toInt()-1).coerceIn(first,n/2)
            var power=0.0
            for(k in first..last)power=max(power,re[k]*re[k]+im[k]*im[k])
            levelDb((sqrt(power)*4.0/n).toFloat()).coerceIn(-120f,0f)
        }
    }
}
