package com.nexus.audio.dsp

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object ImpulseWav {
    fun parse(data:ByteArray):ImpulseResponse {
        require(data.size in 44..262144){"WAV size unsupported"}
        val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        fun id(at:Int)=String(data,at,4,Charsets.US_ASCII)
        require(id(0)=="RIFF" && id(8)=="WAVE"){"Expected RIFF WAV"}
        var p=12;var rate=0;var channels=0;var format=0;var bits=0;var align=0
        var start=-1;var length=0
        while(p+8<=data.size){
            val n=b.getInt(p+4);require(n>=0 && n<=data.size-p-8){"Invalid WAV chunk"}
            if(id(p)=="fmt "){
                require(n>=16)
                format=b.getShort(p+8).toInt() and 65535
                channels=b.getShort(p+10).toInt() and 65535
                rate=b.getInt(p+12);align=b.getShort(p+20).toInt() and 65535;bits=b.getShort(p+22).toInt() and 65535
            }else if(id(p)=="data"){require(start<0);start=p+8;length=n}
            p+=8+n+(n and 1)
        }
        require(channels in 1..2 && rate in 8000..192000 && start>=0)
        require((format==1 && bits in listOf(16,24,32)) || (format==3 && bits==32)){"Use PCM16/24/32 or float32 WAV"}
        require(align==channels*(bits/8) && length%align==0)
        val count=length/align
        require(count in 1..512){"Impulse must contain 1–512 frames; longer IRs are not truncated"}
        b.position(start)
        fun read():Float=when {
            format==3->b.float
            bits==16->b.short/32768f
            bits==24->{val x=(b.get().toInt() and 255) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() shl 16);x/8388608f}
            else->(b.int/2147483648.0).toFloat()
        }
        val left=ArrayList<Float>(count);val right=ArrayList<Float>(count)
        repeat(count){val x=read();left.add(x);right.add(if(channels==2)read() else x)}
        return ImpulseResponse(rate,left,right)
    }
}
