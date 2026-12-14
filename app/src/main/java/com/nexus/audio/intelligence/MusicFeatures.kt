package com.nexus.audio.intelligence

import kotlin.math.*

data class MusicAnalysis(val uri:String,val modified:Long,val size:Long,val seconds:Double,
    val bpm:Double?,val tempoConfidence:Double,val key:String?,val keyConfidence:Double,
    val rmsDb:Double,val peakDb:Double,val crestDb:Double,val energy:Double,
    val bass:Double,val mid:Double,val treble:Double,val clipped:Long) {
    fun matches(modified:Long,size:Long)=this.modified==modified && this.size==size
}
internal fun amplitudeDb(x:Double)=20*log10(max(x,1e-6))
internal data class Estimate<T>(val value:T?,val confidence:Double)
internal fun estimateTempo(onsets:List<Double>,hopSeconds:Double):Estimate<Double>{
    if(onsets.size<100 || hopSeconds<=0)return Estimate(null,0.0)
    val mean=onsets.average()
    val values=onsets.map { it-mean }
    val minLag=ceil(60/(200*hopSeconds)).toInt().coerceAtLeast(1)
    val maxLag=floor(60/(60*hopSeconds)).toInt().coerceAtMost(values.size/3)
    if(maxLag<=minLag)return Estimate(null,0.0)
    fun corr(lag:Int):Double{
        var xy=0.0;var xx=0.0;var yy=0.0
        for(i in lag until values.size){val a=values[i];val b=values[i-lag];xy+=a*b;xx+=a*a;yy+=b*b}
        return if(xx*yy>1e-12)xy/sqrt(xx*yy) else 0.0
    }
    val scores=DoubleArray(maxLag+1)
    for(l in minLag..maxLag)scores[l]=corr(l)
    val highest=(minLag..maxLag).maxByOrNull { scores[it] } ?: return Estimate(null,0.0)
    // Prefer the shortest strong local maximum to reduce half-tempo ambiguity.
    val best=(minLag..maxLag).firstOrNull { l -> scores[l]>=scores[highest]-.025 && (l==minLag || scores[l]>=scores[l-1]) && (l==maxLag || scores[l]>=scores[l+1]) } ?: highest
    val strength=scores[best].coerceIn(0.0,1.0)
    if(strength<.18)return Estimate(null,strength)
    val delta=if(best>minLag && best<maxLag){
        val a=scores[best-1];val b=scores[best];val c=scores[best+1];val d=a-2*b+c
        if(abs(d)>1e-9)(.5*(a-c)/d).coerceIn(-.5,.5) else 0.0
    }else 0.0
    return Estimate(60/(hopSeconds*(best+delta)),strength)
}
internal fun estimateKey(chroma:DoubleArray):Estimate<String>{
    val major=doubleArrayOf(6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88)
    val minor=doubleArrayOf(6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17)
    val names=listOf("C","C#","D","D#","E","F","F#","G","G#","A","A#","B")
    if(chroma.size!=12 || chroma.sum()<1e-9)return Estimate(null,0.0)
    val mean=chroma.average()
    val candidates=mutableListOf<Pair<String,Double>>()
    for(root in 0..11)for((name,profile) in listOf("major" to major,"minor" to minor)){
        val m=profile.average();var xy=0.0;var xx=0.0;var yy=0.0
        for(i in 0..11){val a=chroma[(root+i)%12]-mean;val b=profile[i]-m;xy+=a*b;xx+=a*a;yy+=b*b}
        candidates.add((names[root]+" "+name) to if(xx*yy>1e-12)xy/sqrt(xx*yy) else 0.0)
    }
    val sorted=candidates.sortedByDescending{it.second}
    val best=sorted[0];val confidence=(best.second-sorted[1].second).coerceIn(0.0,1.0)
    return Estimate(best.first.takeIf{best.second>=.45 && confidence>=.025},confidence)
}
/** Streaming feature accumulator. Full-rate RMS/peak; bounded low-rate spectral analysis. */
internal class FeatureAnalyzer(private val rate:Int,private val channels:Int){
    private val n=4096
    private val step=(rate/12000).coerceAtLeast(1)
    private val spectralRate=rate.toDouble()/step
    private val hop=n/8
    private val ring=DoubleArray(n);private val re=DoubleArray(n);private val im=DoubleArray(n)
    private val window=DoubleArray(n){.5-.5*cos(2*PI*it/(n-1))}
    private var cursor=0;private var sampled=0L;private var downCount=0;private var downSum=0.0
    private var count=0L;private var squares=0.0;private var peak=0.0;private var clips=0L
    private val chroma=DoubleArray(12);private val bands=DoubleArray(3)
    private val previous=DoubleArray(n/2+1);private val onsets=mutableListOf<Double>()
    fun add(frame:FloatArray){
        var mono=0.0
        for(i in 0 until channels){val x=frame[i].toDouble().takeIf{it.isFinite()} ?: 0.0;mono+=x
            squares+=x*x;peak=max(peak,abs(x));if(abs(x)>=.9999)clips++;count++}
        downSum+=mono/channels
        if(++downCount>=step){
            ring[cursor]=downSum/step;cursor=(cursor+1)%n;sampled++;downCount=0;downSum=0.0
            if(sampled>=n && (sampled-n)%hop==0L) spectrum()
        }
    }
    private fun spectrum(){
        for(i in 0 until n){re[i]=ring[(cursor+i)%n]*window[i];im[i]=0.0}
        var j=0
        for(i in 1 until n){var bit=n shr 1;while(j and bit!=0){j=j xor bit;bit=bit shr 1};j=j xor bit
            if(i<j){val x=re[i];re[i]=re[j];re[j]=x}}
        var len=2
        while(len<=n){val angle=-2*PI/len;val c=cos(angle);val s=sin(angle)
            for(base in 0 until n step len){var wr=1.0;var wi=0.0
                for(k in 0 until len/2){val a=base+k;val b=a+len/2;val x=re[b]*wr-im[b]*wi;val y=re[b]*wi+im[b]*wr
                    re[b]=re[a]-x;im[b]=im[a]-y;re[a]+=x;im[a]+=y;val next=wr*c-wi*s;wi=wr*s+wi*c;wr=next}}
            len*=2}
        var flux=0.0
        for(k in 1 until n/2){
            val f=k*spectralRate/n;val power=re[k]*re[k]+im[k]*im[k]
            val magnitude=ln(1+sqrt(power));flux+=max(0.0,magnitude-previous[k]);previous[k]=magnitude
            if(f>=20)bands[if(f<250)0 else if(f<2000)1 else 2]+=power
            if(f in 65.0..4000.0 && power>re[k-1]*re[k-1]+im[k-1]*im[k-1] && power>re[k+1]*re[k+1]+im[k+1]*im[k+1]){
                val note=(69+12*log2(f/440)).roundToInt()
                chroma[Math.floorMod(note,12)]+=sqrt(power)
            }
        }
        onsets.add(flux)
    }
    fun finish(uri:String,modified:Long,size:Long):MusicAnalysis{
        require(count>0){"No decoded audio"}
        val rms=amplitudeDb(sqrt(squares/count));val pk=amplitudeDb(peak)
        val tempo=estimateTempo(onsets,hop/spectralRate);val key=estimateKey(chroma)
        val sum=bands.sum()
        fun portion(i:Int)=if(sum>0)bands[i]/sum else 0.0
        return MusicAnalysis(uri,modified,size,count.toDouble()/channels/rate,tempo.value,tempo.confidence,key.value,key.confidence,
            rms,pk,max(0.0,pk-rms),((rms+45)/40).coerceIn(0.0,1.0),portion(0),portion(1),portion(2),clips)
    }
}
