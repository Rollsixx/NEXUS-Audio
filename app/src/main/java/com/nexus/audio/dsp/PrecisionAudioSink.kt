package com.nexus.audio.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import com.nexus.audio.studio.*
import com.nexus.audio.performance.PerformanceRuntime

/**
 * One input buffer maps to exactly one same-duration output buffer. Retain a
 * staging buffer across partial writes; do not reprocess an already queued buffer.
 * DefaultAudioSink remains responsible for timestamps, AudioTrack and gapless trimming.
 */
@OptIn(UnstableApi::class)
internal class PrecisionAudioSink(sink:AudioSink,private val inspector:OutputInspector):ForwardingAudioSink(sink) {
    private var format:Format?=null
    private var core:DspCore?=null
    private var studioMonitor:MonitorProcessor?=null
    private var liveScope:LiveScope?=null
    private var scopeTime=0L
    private var headphones:HeadphoneProcessor?=null
    private var lastDirect:ByteBuffer?=null
    private var frame=FloatArray(0)
    private var pendingSource:ByteBuffer?=null
    private var staging=ByteBuffer.allocateDirect(0).order(ByteOrder.LITTLE_ENDIAN)
    private val quantizer=PcmQuantizer()
    private var lastSettings:DspSettings?=null
    private var gain=1f
    private var gainSmooth=0f
    private val bypassMonitor=MonitorSettings()
    private var cachedHp:HeadphoneState?=null
    private var cachedRoute:String?=null
    private var cachedCorrection:HeadphoneProfile?=null
    private var fft:Spectrum?=null
    private var meterCount=0L
    private var squares=0.0
    private var peak=0f
    private var inputPeak=0f
    private var reduction=0f
    private var limiter=0f
    private var lastMeter=0L
    private fun bytes(encoding:Int)=when(encoding){
        C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->2
        C.ENCODING_PCM_24BIT,C.ENCODING_PCM_24BIT_BIG_ENDIAN->3
        C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN,C.ENCODING_PCM_FLOAT->4
        else->0
    }
    override fun configure(inputFormat:Format,specifiedBufferSize:Int,outputChannels:IntArray?) {
        val trim=inputFormat.encoderDelay>0 || inputFormat.encoderPadding>0
        // Float chain in Media3 1.5.1 lacks TrimmingAudioProcessor. For gapless
        // metadata, feed PCM16 to the standard chain so trimming remains active.
        val convert=trim && inputFormat.sampleMimeType==MimeTypes.AUDIO_RAW && bytes(inputFormat.pcmEncoding)>2
        val downstream=if(convert)inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build() else inputFormat
        super.configure(downstream,specifiedBufferSize,outputChannels)
        format=inputFormat
        resetProcessing()
        AudiophileRuntime.changePath{it.copy(inputRate=inputFormat.sampleRate,inputChannels=inputFormat.channelCount,
            inputEncoding=encodingLabel(inputFormat.pcmEncoding),gaplessTrim=trim)}
    }
    private fun resetProcessing(){
        pendingSource=null;lastDirect=null;staging.clear();staging.limit(0)
        val f=format
        core=if(f!=null && f.sampleRate>0 && f.channelCount in 1..8)DspCore(f.sampleRate,f.channelCount,1f) else null
        headphones=if(f!=null && f.sampleRate>0 && f.channelCount in 1..2)HeadphoneProcessor(f.sampleRate,f.channelCount) else null
        studioMonitor=if(f!=null && f.sampleRate>0 && f.channelCount in 1..2)MonitorProcessor(f.sampleRate,f.channelCount) else null
        liveScope=null;scopeTime=0L;StudioRuntime.clearLive()
        frame=FloatArray(f?.channelCount?.coerceIn(0,8) ?: 0)
        lastSettings=null;gain=1f;cachedHp=null;cachedRoute=null;cachedCorrection=null
        gainSmooth=if(f!=null && f.sampleRate>0)(1-exp(-1.0/(f.sampleRate*.02))).toFloat() else 0f
        fft=null;lastMeter=0;resetMeter();DspRuntime.clearMeters()
    }
    private fun resetMeter(){meterCount=0;squares=0.0;peak=0f;inputPeak=0f;reduction=0f;limiter=0f}
    override fun flush(){super.flush();resetProcessing();inspector.clear()}
    override fun reset(){super.reset();format=null;staging=ByteBuffer.allocateDirect(0);resetProcessing();inspector.clear();AudiophileRuntime.clearInput()}
    private fun read(input:ByteBuffer,encoding:Int):Float = when(encoding) {
        C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->input.short/32768f
        C.ENCODING_PCM_24BIT->{
            val x=(input.get().toInt() and 255) or ((input.get().toInt() and 255) shl 8) or (input.get().toInt() shl 16)
            x/8388608f
        }
        C.ENCODING_PCM_24BIT_BIG_ENDIAN->{
            val x=(input.get().toInt() shl 16) or ((input.get().toInt() and 255) shl 8) or (input.get().toInt() and 255)
            x/8388608f
        }
        C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN->(input.int/2147483648.0).toFloat()
        C.ENCODING_PCM_FLOAT->input.float
        else->0f
    }
    private fun write(output:ByteBuffer,encoding:Int,value:Float,dither:Boolean):Float {
        val x=if(value.isFinite())value.coerceIn(-1f,1f) else 0f
        return when(encoding){
            C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->{val q=quantizer.quantize(x,16,dither);output.putShort(q.toShort());q/32768f}
            C.ENCODING_PCM_24BIT,C.ENCODING_PCM_24BIT_BIG_ENDIAN->{
                val q=quantizer.quantize(x,24,false).toInt()
                if(encoding==C.ENCODING_PCM_24BIT_BIG_ENDIAN){output.put((q shr 16).toByte());output.put((q shr 8).toByte());output.put(q.toByte())}
                else{output.put(q.toByte());output.put((q shr 8).toByte());output.put((q shr 16).toByte())}
                q/8388608f
            }
            C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN->{val q=quantizer.quantize(x,32,false);output.putInt(q.toInt());(q/2147483648.0).toFloat()}
            C.ENCODING_PCM_FLOAT->{output.putFloat(x);x}
            else->x
        }
    }
    private fun order(encoding:Int)=if(encoding==C.ENCODING_PCM_16BIT_BIG_ENDIAN || encoding==C.ENCODING_PCM_24BIT_BIG_ENDIAN || encoding==C.ENCODING_PCM_32BIT_BIG_ENDIAN)ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
    override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean {
        if(pendingSource!=null){
            check(pendingSource===buffer)
            val done=super.handleBuffer(staging,presentationTimeUs,encodedAccessUnitCount)
            if(done){buffer.position(buffer.limit());pendingSource=null}
            return done
        }
        if(lastDirect!=null){
            check(lastDirect===buffer)
            val done=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
            if(done)lastDirect=null
            return done
        }
        val f=format ?: return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
        val dsp=core ?: return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
        val encoding=f.pcmEncoding
        val width=bytes(encoding)
        if(f.sampleMimeType!=MimeTypes.AUDIO_RAW || width==0 || frame.isEmpty())return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
        val trim=f.encoderDelay>0 || f.encoderPadding>0
        val targetEncoding=if(trim && width>2)C.ENCODING_PCM_16BIT else encoding
        val audiophile=AudiophileRuntime.settings.value
        if(audiophile.unprocessed)gain=1f
        val settings=DspRuntime.settings.value
        val effective=if(audiophile.unprocessed)settings.copy(enabled=false) else settings
        if(effective!=lastSettings){dsp.configure(effective);lastSettings=effective}
        val replay=AudiophileRuntime.tags.value.gain(audiophile)
        val targetGain=dbGain(replay)
        val process=effective.enabled && frame.size<=2
        val hp=HeadphoneRuntime.state.value
        val route=AudiophileRuntime.path.value.route?.profileKey
        if(hp!==cachedHp || route!=cachedRoute){cachedHp=hp;cachedRoute=route;cachedCorrection=hp.resolve(route)}
        val correction=if(audiophile.unprocessed || frame.size>2)null else cachedCorrection
        headphones?.configure(correction,hp.headroom)
        val correcting=correction!=null && headphones!=null
        val gainActive=!audiophile.unprocessed && (targetGain!=1f || gain!=1f)
        val convert=encoding!=targetEncoding
        val analyze=DspRuntime.analyze
        val monitor=if(audiophile.unprocessed || !StudioRuntime.visible || !DspRuntime.foreground)bypassMonitor else StudioRuntime.monitor.value
        studioMonitor?.configure(monitor)
        val monitoring=monitor.active && studioMonitor!=null
        val scopeActive=StudioRuntime.visible && DspRuntime.foreground
        if(!scopeActive)liveScope=null else if(liveScope==null)liveScope=LiveScope(frame.size,f.sampleRate)
        if(!analyze){fft=null;resetMeter()}
        else if(fft==null)fft=Spectrum(f.sampleRate)
        if(!process && !gainActive && !convert && !analyze && !correcting && !monitoring && !scopeActive){gain=1f;val done=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount);if(!done)lastDirect=buffer;return done}
        val frameBytes=width*frame.size
        if(buffer.remaining()%frameBytes!=0) {
            // PCM renderer normally supplies whole frames; never corrupt a partial frame.
            if(convert)throw IllegalStateException("Unaligned high-resolution PCM buffer")
            return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
        }
        val began=System.nanoTime()
        val frames=buffer.remaining()/frameBytes
        val required=buffer.remaining()/width*bytes(targetEncoding)
        if(staging.capacity()<required)staging=ByteBuffer.allocateDirect(required)
        staging.clear();staging.order(order(targetEncoding))
        val input=buffer.duplicate().order(order(encoding))
        val modifying=process || gainActive || convert || correcting || monitoring
        val smooth=gainSmooth
        val dither=audiophile.dither && !audiophile.unprocessed && targetEncoding==C.ENCODING_PCM_16BIT && modifying
        while(input.remaining()>=frameBytes){
            val start=input.position()
            gain=if(audiophile.unprocessed || abs(targetGain-gain)<.000001f)targetGain else gain+(targetGain-gain)*smooth
            for(i in frame.indices){val x=read(input,encoding);frame[i]=if(x.isFinite())x else 0f;if(analyze)inputPeak=max(inputPeak,abs(frame[i]))}
            if(gainActive)for(i in frame.indices)frame[i]*=gain
            if(correcting)headphones?.process(frame)
            if(process)dsp.process(frame)
            if(scopeActive)liveScope?.add(frame)
            if(monitoring)studioMonitor?.process(frame)
            if(modifying)for(i in frame.indices)frame[i]=write(staging,targetEncoding,frame[i],dither)
            else for(i in 0 until frameBytes)staging.put(input.get(start+i))
            if(analyze){
                var sum=0f
                for(x in frame){peak=max(peak,abs(x));squares+=x.toDouble()*x;meterCount++;sum+=x}
                fft?.add(sum/frame.size)
                if(process){reduction=max(reduction,1f-dsp.compressionReduction);limiter=max(limiter,1f-dsp.limiterReduction)}
            }
        }
        staging.flip();staging.order(ByteOrder.LITTLE_ENDIAN);pendingSource=buffer
        val now=android.os.SystemClock.elapsedRealtime()
        if(scopeActive && now-scopeTime>=100){liveScope?.let{StudioRuntime.publish(it.snapshot(now))};scopeTime=now}
        if(analyze && meterCount>0 && now-lastMeter>=100){
            val s=fft
            DspRuntime.publish(DspMeter(f.sampleRate,frame.size,levelDb(peak),levelDb(sqrt(squares/meterCount).toFloat()),levelDb(inputPeak),
                -levelDb(1f-reduction),-levelDb(1f-limiter),dsp.clipped,s?.analyze().orEmpty(),s?.frequencies.orEmpty(),now,process || gainActive || correcting))
            lastMeter=now;resetMeter()
        }
        PerformanceRuntime.processed(System.nanoTime()-began,frames,f.sampleRate)
        val done=super.handleBuffer(staging,presentationTimeUs,encodedAccessUnitCount)
        if(done){buffer.position(buffer.limit());pendingSource=null}
        return done
    }
}
