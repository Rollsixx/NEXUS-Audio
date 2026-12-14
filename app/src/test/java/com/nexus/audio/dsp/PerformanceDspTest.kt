package com.nexus.audio.dsp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PerformanceDspTest {
    @Test fun fftMatchesDirectDftForComplexInput(){
        val n=32
        val real=DoubleArray(n){sin(it*.37)+cos(it*.13)}
        val imag=DoubleArray(n){cos(it*.21)*.3}
        val re=real.copyOf();val im=imag.copyOf()
        FftPlan(n).transform(re,im)
        for(k in 0 until n){
            var expectedRe=0.0;var expectedIm=0.0
            for(t in 0 until n){
                val a=-2*PI*k*t/n
                expectedRe+=real[t]*cos(a)-imag[t]*sin(a)
                expectedIm+=real[t]*sin(a)+imag[t]*cos(a)
            }
            assertEquals(expectedRe,re[k],1e-8)
            assertEquals(expectedIm,im[k],1e-8)
        }
    }
    @Test fun fftPlanCanBeReusedWithFreshInput(){
        val n=64;val plan=FftPlan(n)
        repeat(3){offset->
            val re=DoubleArray(n);val im=DoubleArray(n);re[offset]=1.0
            plan.transform(re,im)
            for(k in 0 until n)assertEquals(1.0,hypot(re[k],im[k]),1e-9)
        }
        assertTrue(runCatching{FftPlan(30)}.isFailure)
    }
    @Test fun mirroredFirMatchesNaiveConvolutionAcrossWraps(){
        val left=listOf(.25f,-.5f,.1f,.3f,.07f)
        val right=listOf(.4f,.2f,-.1f)
        val filter=FirFilter(ImpulseResponse(48000,left,right),2)
        val samples=List(256){i->sin(i*.17).toFloat()}
        for(i in samples.indices){
            for(c in 0..1){
                val taps=if(c==0)left else right
                val sign=if(c==0)1f else -1f
                var expected=0.0
                for(k in taps.indices)if(i>=k)expected+=taps[k].toDouble()*samples[i-k]*sign
                assertEquals(expected.toFloat(),filter.process(c,samples[i]*sign),1e-6f)
            }
        }
    }
    @Test fun singleTapPreservesSampleAndEmptyBiquadSanitizes(){
        val fir=FirFilter(ImpulseResponse(48000,listOf(1f)),1)
        repeat(10){assertEquals(.33f,fir.process(0,.33f),0f)}
        val bank=FilterBank(emptyList(),48000,1)
        assertEquals(-.2f,bank.process(0,-.2f),0f)
        assertEquals(0f,bank.process(0,Float.NaN),0f)
    }
}
