package com.nexus.audio.lyrics

import java.io.InputStream
import java.nio.charset.Charset

internal object EmbeddedLyrics {
    private const val MAX = 8 * 1024 * 1024
    private fun InputStream.readExact(n: Int): ByteArray? {
        if (n < 0 || n > MAX) return null
        val bytes = ByteArray(n)
        var at = 0
        while (at < n) { val got = read(bytes,at,n-at); if (got <= 0) return null; at += got }
        return bytes
    }
    private fun be(a: ByteArray, start: Int, n: Int, sync: Boolean = false): Int {
        var v = 0
        for (i in start until start+n) v = (v shl if (sync) 7 else 8) or (a[i].toInt() and if (sync) 127 else 255)
        return v
    }
    private fun charset(enc: Int): Charset = when(enc) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    private fun end(a: ByteArray, start: Int, wide: Boolean): Int {
        var p = start
        val step = if(wide) 2 else 1
        while (p + step <= a.size) {
            if (a[p].toInt() == 0 && (!wide || a[p+1].toInt() == 0)) return p
            p += step
        }
        return a.size
    }
    private fun decode(a: ByteArray, start: Int, stop: Int, enc: Int): String =
        if (start >= stop || stop > a.size) "" else String(a,start,stop-start,charset(enc)).trim('\u0000','\uFEFF')
    fun extract(input: InputStream): String? {
        val head = input.readExact(4) ?: return null
        if (String(head,Charsets.ISO_8859_1) == "fLaC") return flac(input)
        if (String(head,0,3,Charsets.ISO_8859_1) != "ID3") return null
        val version = head[3].toInt()
        if (version !in 3..4) return null
        val rest = input.readExact(6) ?: return null
        // Do not misdecode compressed, unsynchronized or extended-header tags.
        if (rest[1].toInt() and 0xC0 != 0) return null
        val data = input.readExact(be(rest,2,4,true)) ?: return null
        var p = 0
        var plain: String? = null
        while (p+10 <= data.size) {
            val id = String(data,p,4,Charsets.ISO_8859_1)
            val size = be(data,p+4,4,version==4)
            if (size <= 0 || size > data.size-p-10) break
            val flags = data[p+9].toInt() and 255
            if (flags == 0 && (id == "USLT" || id == "SYLT")) {
                val a = data.copyOfRange(p+10,p+10+size)
                if(a.size >= 5) {
                    val enc = a[0].toInt() and 255
                    if(enc in 0..3) {
                        val wide = enc == 1 || enc == 2
                        val step = if(wide) 2 else 1
                        if(id=="USLT") {
                            val begin = end(a,4,wide)+step
                            plain = decode(a,begin,a.size,enc).takeIf { it.isNotBlank() } ?: plain
                        } else if(a.size >= 7 && a[4].toInt()==2) {
                            var at = end(a,6,wide)+step
                            val lines = mutableListOf<String>()
                            while(at+step+4 <= a.size) {
                                val stop = end(a,at,wide)
                                val stamp = stop+step
                                if(stamp+4 > a.size) break
                                val ms = be(a,stamp,4).toLong() and 0xffffffffL
                                if(ms <= 86400000) {
                                    val m = ms/60000; val s = (ms/1000)%60; val f = ms%1000
                                    lines.add("["+m+":"+s.toString().padStart(2,'0')+"."+f.toString().padStart(3,'0')+"]"+decode(a,at,stop,enc).replace('\n',' '))
                                }
                                at=stamp+4
                            }
                            if(lines.isNotEmpty()) return lines.joinToString("\n")
                        }
                    }
                }
            }
            p+=10+size
        }
        return plain
    }
    private fun flac(input: InputStream): String? {
        var total = 0
        while(total < MAX) {
            val h=input.readExact(4) ?: return null
            val type=h[0].toInt() and 127
            val length=be(h,1,3)
            total+=length+4
            if(total>MAX) return null
            val data=input.readExact(length) ?: return null
            if(type==4) {
                var at=0
                fun nextInt(): Int? {
                    if(at+4>data.size) return null
                    var n=0
                    for(i in 0..3) n=n or ((data[at+i].toInt() and 255) shl (8*i))
                    at+=4; return n
                }
                val vendor=nextInt() ?: return null
                if(vendor<0 || vendor>data.size-at) return null
                at+=vendor
                val count=nextInt()?.takeIf { it in 0..20000 } ?: return null
                var plain: String?=null
                repeat(count) {
                    val n=nextInt() ?: return null
                    if(n<0 || n>data.size-at) return null
                    val comment=String(data,at,n,Charsets.UTF_8); at+=n
                    val key=comment.substringBefore('=').uppercase(java.util.Locale.ROOT)
                    val value=comment.substringAfter('=',"")
                    if(key=="SYNCEDLYRICS" || key=="SYNCHRONIZEDLYRICS") return value
                    if(key=="LYRICS" || key=="UNSYNCEDLYRICS") plain=value
                }
                return plain
            }
            if(h[0].toInt() and 128 != 0) break
        }
        return null
    }
}
