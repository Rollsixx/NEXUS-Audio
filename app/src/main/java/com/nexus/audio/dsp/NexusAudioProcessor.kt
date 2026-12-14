package com.nexus.audio.dsp

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

@OptIn(UnstableApi::class)
internal class NexusAudioProcessor:BaseAudioProcessor() {
    private var core:DspCore?=null
    private var spectrum:Spectrum?=null
    private var frame=FloatArray(0)
    private var samples=0L
    private var squares=0.0
    private var peak=0f
    private var inputPeak=0f
    private var reduction=0f
    private var limitReduction=0f
    private var lastPublish=0L
    private var wasAnalyzing=false
    private var lastSettings:DspSettings?=null
    override fun onConfigure(inputAudioFormat:AudioFormat):AudioFormat =
        if(inputAudioFormat.encoding==C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in 1..8) inputAudioFormat else AudioFormat.NOT_SET
    override fun onFlush() {
        val channels=inputAudioFormat.channelCount
        val rate=inputAudioFormat.sampleRate
        core=if(channels in 1..8 && rate>0)DspCore(rate,channels) else null
        frame=FloatArray(channels.coerceIn(0,8))
        spectrum=null;wasAnalyzing=false;lastSettings=null
        resetWindow();lastPublish=0
        DspRuntime.clearMeters()
    }
    private fun resetWindow(){samples=0;squares=0.0;peak=0f;inputPeak=0f;reduction=0f;limitReduction=0f}
    override fun onReset(){core=null;spectrum=null;frame=FloatArray(0);lastSettings=null;wasAnalyzing=false;DspRuntime.clearMeters()}
    override fun queueInput(inputBuffer:ByteBuffer) {
        val output=replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val processor=core
        val channels=frame.size
        if(processor==null || channels==0){output.put(inputBuffer);output.flip();return}
        val settings=DspRuntime.settings.value
        if(settings!=lastSettings){processor.configure(settings);lastSettings=settings}
        val processing=settings.enabled && channels in 1..2
        val analyze=DspRuntime.analyze
        if(analyze!=wasAnalyzing){
            spectrum=if(analyze) Spectrum(inputAudioFormat.sampleRate) else null
            wasAnalyzing=analyze;resetWindow();lastPublish=0
        }
        if(!processing && !analyze) {output.put(inputBuffer);output.flip();return}
        val frameBytes=channels*2
        while(inputBuffer.remaining()>=frameBytes){
            val start=inputBuffer.position()
            for(i in 0 until channels)frame[i]=inputBuffer.short/32768f
            processor.process(frame)
            if(processing){
                for(i in 0 until channels){
                    val quantized=(frame[i]*32768f).roundToInt().coerceIn(-32768,32767)
                    output.putShort(quantized.toShort())
                    frame[i]=quantized/32768f
                }
            } else {
                // Preserve each incoming PCM sample exactly in bypass/multichannel mode.
                for(i in 0 until channels)output.putShort(inputBuffer.getShort(start+i*2))
            }
            if(analyze){
                inputPeak=max(inputPeak,processor.inputPeak)
                reduction=max(reduction,1f-processor.compressionReduction.coerceIn(0f,1f));limitReduction=max(limitReduction,1f-processor.limiterReduction.coerceIn(0f,1f))
                var sum=0f
                for(i in 0 until channels){
                    val sample=frame[i];peak=max(peak,abs(sample));squares+=sample.toDouble()*sample;samples++;sum+=sample
                }
                spectrum?.add(sum/channels)
            }
        }
        // Media3 provides frame-aligned PCM; preserve an unexpected remainder.
        output.put(inputBuffer)
        output.flip()
        val now=SystemClock.elapsedRealtime()
        if(analyze && samples>0 && now-lastPublish>=100){
            val fft=spectrum
            DspRuntime.publish(DspMeter(inputAudioFormat.sampleRate,channels,levelDb(peak),
                levelDb(sqrt(squares/samples).toFloat()),levelDb(inputPeak),-levelDb(1f-reduction),-levelDb(1f-limitReduction),
                processor.clipped,fft?.analyze().orEmpty(),fft?.frequencies.orEmpty(),now,processing))
            resetWindow();lastPublish=now
        }
    }
}
