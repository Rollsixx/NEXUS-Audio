package com.nexus.audio.dsp

import kotlin.math.*

/** RBJ audio EQ cookbook coefficients, normalized to a0=1. Shelves use fixed S=1. */
internal data class Biquad(val b0:Double,val b1:Double,val b2:Double,val a1:Double,val a2:Double) {
    fun magnitudeDb(hz:Double,rate:Int):Double {
        val w=2*PI*hz/rate
        val c=cos(w);val s=sin(w);val c2=cos(2*w);val s2=sin(2*w)
        val num=hypot(b0+b1*c+b2*c2,b1*s+b2*s2)
        val den=hypot(1+a1*c+a2*c2,a1*s+a2*s2)
        return 20*log10((num/max(den,1e-15)).coerceAtLeast(1e-12))
    }
    companion object {
        fun design(band:EqBand,rate:Int):Biquad? {
            val b=band.sanitized()
            if(!b.effective || rate<100 || b.frequency>=rate*.5)return null
            val w=2*PI*b.frequency/rate;val c=cos(w);val s=sin(w)
            val a=10.0.pow(b.gainDb/40.0);val alpha=s/(2*b.q)
            var b0=1.0;var b1=0.0;var b2=0.0;var a0=1.0;var a1=0.0;var a2=0.0
            when(b.type){
                FilterType.PEAK->{b0=1+alpha*a;b1=-2*c;b2=1-alpha*a;a0=1+alpha/a;a1=-2*c;a2=1-alpha/a}
                FilterType.LOW_PASS->{b0=(1-c)/2;b1=1-c;b2=b0;a0=1+alpha;a1=-2*c;a2=1-alpha}
                FilterType.HIGH_PASS->{b0=(1+c)/2;b1=-(1+c);b2=b0;a0=1+alpha;a1=-2*c;a2=1-alpha}
                FilterType.NOTCH->{b0=1.0;b1=-2*c;b2=1.0;a0=1+alpha;a1=-2*c;a2=1-alpha}
                FilterType.LOW_SHELF->{
                    val beta=s*sqrt(2*a)
                    b0=a*((a+1)-(a-1)*c+beta);b1=2*a*((a-1)-(a+1)*c);b2=a*((a+1)-(a-1)*c-beta)
                    a0=(a+1)+(a-1)*c+beta;a1=-2*((a-1)+(a+1)*c);a2=(a+1)+(a-1)*c-beta
                }
                FilterType.HIGH_SHELF->{
                    val beta=s*sqrt(2*a)
                    b0=a*((a+1)+(a-1)*c+beta);b1=-2*a*((a-1)+(a+1)*c);b2=a*((a+1)+(a-1)*c-beta)
                    a0=(a+1)-(a-1)*c+beta;a1=2*((a-1)-(a+1)*c);a2=(a+1)-(a-1)*c-beta
                }
            }
            val result=Biquad(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)
            // Jury stability conditions for a normalized real second-order denominator.
            return result.takeIf { listOf(it.b0,it.b1,it.b2,it.a1,it.a2).all(Double::isFinite) &&
                abs(it.a2)<1 && 1+it.a1+it.a2>0 && 1-it.a1+it.a2>0 }
        }
    }
}
internal class FilterBank(bands:List<EqBand>,rate:Int,channels:Int) {
    private val filters=bands.mapNotNull { Biquad.design(it,rate) }.toTypedArray()
    private val z1=Array(channels){DoubleArray(filters.size)}
    private val z2=Array(channels){DoubleArray(filters.size)}
    fun process(channel:Int,input:Float):Float {
        if(filters.isEmpty())return if(input.isFinite())input else 0f
        val state1=z1[channel];val state2=z2[channel]
        var x=input.toDouble()
        for(i in filters.indices) {
            val c=filters[i];val y=c.b0*x+state1[i]
            state1[i]=c.b1*x-c.a1*y+state2[i]
            state2[i]=c.b2*x-c.a2*y
            if(!y.isFinite() || !state1[i].isFinite() || !state2[i].isFinite()){
                state1[i]=0.0;state2[i]=0.0;return 0f
            }
            x=y
        }
        return x.toFloat().takeIf { it.isFinite() } ?: 0f
    }
}
/** Crossfade old/new stable banks instead of interpolating potentially unstable coefficients. */
internal class EqProcessor(private val rate:Int,private val channels:Int) {
    private val length=max(1,rate/50)
    private var current=FilterBank(emptyList(),rate,channels)
    private var requested=emptyList<EqBand>()
    private var target:FilterBank?=null
    private var pending:List<EqBand>?=null
    private var position=0
    fun configure(eq:EqSettings,master:Boolean) {
        val next=if(master && eq.enabled)eq.bands.filter { it.effective && it.frequency<rate*.5 } else emptyList()
        if(next==requested)return
        requested=next
        if(target!=null)pending=next else start(next)
    }
    private fun start(bands:List<EqBand>) {target=FilterBank(bands,rate,channels);position=0}
    fun reset(eq:EqSettings,master:Boolean) {
        requested=if(master && eq.enabled)eq.bands.filter { it.effective && it.frequency<rate*.5 } else emptyList()
        current=FilterBank(requested,rate,channels);target=null;pending=null;position=0
    }
    fun process(frame:FloatArray) {
        val next=target
        val mix=position.toFloat()/length
        for(i in 0 until channels) {
            val x=frame[i];val old=current.process(i,x)
            frame[i]=if(next==null)old else old*(1-mix)+next.process(i,x)*mix
        }
        if(next!=null && ++position>=length) {
            current=next;target=null
            pending?.let { pending=null;start(it) }
        }
    }
}
internal fun eqResponse(eq:EqSettings,rate:Int,points:Int=180):List<Pair<Float,Float>> {
    if(rate<100)return emptyList()
    val end=min(20000.0,rate*.499)
    val filters=if(eq.enabled)eq.bands.mapNotNull { Biquad.design(it,rate) } else emptyList()
    return List(points.coerceAtLeast(2)){i ->
        val f=20.0*(end/20).pow(i.toDouble()/(points.coerceAtLeast(2)-1))
        f.toFloat() to filters.sumOf { it.magnitudeDb(f,rate) }.toFloat()
    }
}
