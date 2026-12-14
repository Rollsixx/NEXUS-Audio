package com.nexus.audio.intelligence

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import com.nexus.audio.library.LibraryTrack
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decode a bounded prefix, never play or alter the source file. */
internal suspend fun analyzeTrack(context:Context,track:LibraryTrack):MusicAnalysis {
    var analyzer:FeatureAnalyzer?=null
    decodeTrack(context,track.uri){rate,channels,frame->
        val a=analyzer ?: FeatureAnalyzer(rate,channels).also{analyzer=it}
        a.add(frame)
    }
    return requireNotNull(analyzer){"No decoded audio"}.finish(track.uri,track.modifiedSeconds,track.sizeBytes)
}
internal suspend fun decodeTrack(context:Context,uri:String,onFrame:(Int,Int,FloatArray)->Unit) {
    val extractor=MediaExtractor()
    var codec:MediaCodec?=null
    var started=false
    try {
        extractor.setDataSource(context,Uri.parse(uri),null)
        val index=(0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true }
            ?: error("No audio track")
        extractor.selectTrack(index)
        val format=extractor.getTrackFormat(index)
        val mime=requireNotNull(format.getString(MediaFormat.KEY_MIME))
        var rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var encoding=AudioFormat.ENCODING_PCM_16BIT
        var frames=0L
        var frame=FloatArray(0)
        fun consume(buffer:ByteBuffer){
            require(rate in 8000..192000 && channels in 1..8){"Unsupported decoded format"}
            if(frame.size!=channels)frame=FloatArray(channels)
            val width=when(encoding){AudioFormat.ENCODING_PCM_16BIT->2;AudioFormat.ENCODING_PCM_FLOAT,AudioFormat.ENCODING_PCM_32BIT->4;AudioFormat.ENCODING_PCM_24BIT_PACKED->3;AudioFormat.ENCODING_PCM_8BIT->1;else->error("Unsupported PCM encoding")}
            buffer.order(ByteOrder.nativeOrder())
            while(buffer.remaining()>=width*channels && frames<rate*120L){
                for(c in 0 until channels)frame[c]=when(encoding){
                    AudioFormat.ENCODING_PCM_16BIT->buffer.short/32768f
                    AudioFormat.ENCODING_PCM_FLOAT->buffer.float
                    AudioFormat.ENCODING_PCM_32BIT->(buffer.int/2147483648.0).toFloat()
                    AudioFormat.ENCODING_PCM_24BIT_PACKED->{val x=(buffer.get().toInt() and 255) or ((buffer.get().toInt() and 255) shl 8) or (buffer.get().toInt() shl 16);x/8388608f}
                    else->((buffer.get().toInt() and 255)-128)/128f
                }
                onFrame(rate,channels,frame);frames++
            }
        }
        val deadline=SystemClock.elapsedRealtime()+180000L
        if(mime=="audio/raw"){
            encoding=if(format.containsKey(MediaFormat.KEY_PCM_ENCODING))format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            val buffer=ByteBuffer.allocateDirect(2*1024*1024)
            while(frames<rate*120L){
                currentCoroutineContext().ensureActive()
                check(SystemClock.elapsedRealtime()<deadline){"Analysis timed out"}
                buffer.clear();val n=extractor.readSampleData(buffer,0)
                if(n<0)break
                buffer.position(0);buffer.limit(n);consume(buffer)
                if(!extractor.advance())break
            }
        }else{
            val decoder=MediaCodec.createDecoderByType(mime);codec=decoder
            decoder.configure(format,null,null,0);decoder.start();started=true
            val info=MediaCodec.BufferInfo()
            var inputDone=false;var outputDone=false
            while(!outputDone && frames<rate*120L){
                currentCoroutineContext().ensureActive()
                check(SystemClock.elapsedRealtime()<deadline){"Analysis timed out"}
                if(!inputDone){
                    val i=decoder.dequeueInputBuffer(5000)
                    if(i>=0){
                        val input=requireNotNull(decoder.getInputBuffer(i));input.clear()
                        val n=extractor.readSampleData(input,0)
                        if(n<0){decoder.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}
                        else{decoder.queueInputBuffer(i,0,n,extractor.sampleTime.coerceAtLeast(0),0);extractor.advance()}
                    }
                }
                val o=decoder.dequeueOutputBuffer(info,5000)
                if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    val f=decoder.outputFormat
                    val newRate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);val newChannels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(frames==0L || (rate==newRate && channels==newChannels)){"Decoded format changed mid-track"}
                    rate=newRate;channels=newChannels
                    encoding=if(f.containsKey(MediaFormat.KEY_PCM_ENCODING))f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                }else if(o>=0){
                    try{
                        if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                            val buffer=requireNotNull(decoder.getOutputBuffer(o)).duplicate()
                            buffer.position(info.offset);buffer.limit(info.offset+info.size)
                            consume(buffer)
                        }
                        outputDone=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                    }finally{decoder.releaseOutputBuffer(o,false)}
                }
            }
        }
        require(frames>0){"No decoded audio"}
    }finally{
        if(started)runCatching{codec?.stop()}
        runCatching{codec?.release()};extractor.release()
    }
}
