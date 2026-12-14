package com.nexus.audio.dsp

import kotlin.math.*

/** Hann-windowed radix-2 FFT, 24 logarithmic bands, peak-bin amplitude in dBFS. */
internal class Spectrum(private val rate:Int, private val n:Int=2048) {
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
        var j=0
        for(i in 1 until n) {
            var bit=n shr 1
            while(j and bit != 0){j=j xor bit;bit=bit shr 1}
            j=j xor bit
            if(i<j){val t=re[i];re[i]=re[j];re[j]=t}
        }
        var len=2
        while(len<=n){
            val angle=-2*PI/len;val cs=cos(angle);val sn=sin(angle)
            for(start in 0 until n step len){
                var wr=1.0;var wi=0.0
                for(k in 0 until len/2){
                    val a=start+k;val b=a+len/2
                    val vr=re[b]*wr-im[b]*wi;val vi=re[b]*wi+im[b]*wr
                    re[b]=re[a]-vr;im[b]=im[a]-vi;re[a]+=vr;im[a]+=vi
                    val next=wr*cs-wi*sn;wi=wr*sn+wi*cs;wr=next
                }
            };len*=2
        }
        return List(24){band ->
            val first=ceil(edges[band]*n/rate).toInt().coerceIn(1,n/2)
            val last=(ceil(edges[band+1]*n/rate).toInt()-1).coerceIn(first,n/2)
            var peak=0.0
            for(k in first..last)peak=max(peak,hypot(re[k],im[k])*4.0/n)
            levelDb(peak.toFloat()).coerceIn(-120f,0f)
        }
    }
}
