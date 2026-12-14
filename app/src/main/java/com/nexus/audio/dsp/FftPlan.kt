package com.nexus.audio.dsp

import kotlin.math.*

/** Reusable radix-2 plan: no trigonometry, allocation or bit reversal calculation per transform. */
internal class FftPlan(private val n:Int){
    init{require(n>=2 && n and (n-1)==0)}
    private val reversed=IntArray(n){Integer.reverse(it) ushr (32-Integer.numberOfTrailingZeros(n))}
    private val cosines=DoubleArray(n/2){cos(-2*PI*it/n)}
    private val sines=DoubleArray(n/2){sin(-2*PI*it/n)}
    fun transform(re:DoubleArray,im:DoubleArray){
        require(re.size==n && im.size==n)
        for(i in 0 until n){val j=reversed[i];if(j>i){
            val a=re[i];re[i]=re[j];re[j]=a
            val b=im[i];im[i]=im[j];im[j]=b
        }}
        var len=2
        while(len<=n){
            val half=len/2;val stride=n/len
            for(base in 0 until n step len)for(k in 0 until half){
                val a=base+k;val b=a+half;val t=k*stride
                val x=re[b]*cosines[t]-im[b]*sines[t];val y=re[b]*sines[t]+im[b]*cosines[t]
                re[b]=re[a]-x;im[b]=im[a]-y;re[a]+=x;im[a]+=y
            }
            len*=2
        }
    }
}
