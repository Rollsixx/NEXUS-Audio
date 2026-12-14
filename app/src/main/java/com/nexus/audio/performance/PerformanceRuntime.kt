package com.nexus.audio.performance

import java.util.concurrent.atomic.AtomicLong

data class PerformanceSnapshot(val startupMs:Long,val underruns:Long,val lastUnderrunGapMs:Long,
    val processedBuffers:Long,val processingNs:Long,val audioNs:Long,val worstRatioPermille:Long)
object PerformanceRuntime {
    private val startup=AtomicLong(-1)
    private val underruns=AtomicLong()
    private val gap=AtomicLong()
    private val buffers=AtomicLong()
    private val processing=AtomicLong()
    private val audio=AtomicLong()
    private val worst=AtomicLong()
    fun startupMeasured(ms:Long){startup.set(ms.coerceAtLeast(0))}
    fun underrun(elapsedSinceFeedMs:Long){underruns.incrementAndGet();gap.set(elapsedSinceFeedMs)}
    internal fun processed(elapsedNs:Long,frames:Int,rate:Int){
        if(frames<=0 || rate<=0)return
        val duration=frames*1000000000L/rate
        if(duration<=0)return
        buffers.incrementAndGet();processing.addAndGet(elapsedNs);audio.addAndGet(duration)
        val ratio=(elapsedNs.toDouble()/duration*1000).toLong()
        var previous=worst.get()
        while(ratio>previous && !worst.compareAndSet(previous,ratio))previous=worst.get()
    }
    fun snapshot()=PerformanceSnapshot(startup.get(),underruns.get(),gap.get(),buffers.get(),processing.get(),audio.get(),worst.get())
}
