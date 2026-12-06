package com.nexus.audio.metadata

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Conservative container rewriter: no decode/encode and no in-place writes. */
internal object TagWriter {
    private const val MAX = 16 * 1024 * 1024
    private data class Frame(val id: String,val body: ByteArray,val flags: ByteArray)
    private data class Block(val type: Int,val body: ByteArray)
    private fun InputStream.exact(n: Int): ByteArray {
        require(n in 0..MAX) { "Unsupported metadata size" }
        val data=ByteArray(n)
        DataInputStream(this).readFully(data)
        return data
    }
    private fun be(a: ByteArray,at: Int,n: Int,sync: Boolean=false): Int {
        var result=0L
        for(i in at until at+n) {
            val v=a[i].toInt() and 255
            if(sync) require(v<128) { "Invalid synchsafe integer" }
            result=(result shl (if(sync) 7 else 8)) or v.toLong()
        }
        require(result<=Int.MAX_VALUE)
        return result.toInt()
    }
    private fun number(n: Int,count: Int,sync: Boolean=false): ByteArray =
        ByteArray(count) { i -> (n ushr ((count-i-1)*(if(sync)7 else 8)) and (if(sync)127 else 255)).toByte() }
    private fun ascii(s: String)=s.toByteArray(Charsets.ISO_8859_1)
    private fun OutputStream.payload(input: InputStream): String {
        val md=MessageDigest.getInstance("SHA-256")
        val buf=ByteArray(65536); var total=0L
        while(true) {
            val n=input.read(buf)
            if(n<0) break
            if(n==0) continue
            write(buf,0,n); md.update(buf,0,n); total+=n
        }
        require(total>0) { "Empty audio payload" }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun mp3Header(input: BufferedInputStream): Pair<Int,List<Frame>> {
        input.mark(10)
        val head=input.exact(10)
        if(String(head,0,3,Charsets.ISO_8859_1)!="ID3") {
            input.reset()
            require((head[0].toInt() and 255)==255 && (head[1].toInt() and 224)==224) { "Not a supported MP3 stream" }
            return 3 to emptyList()
        }
        val version=head[3].toInt()
        require(version in 3..4 && head[5].toInt()==0) { "Unsupported ID3 header flags or version" }
        val bytes=input.exact(be(head,6,4,true))
        val frames=mutableListOf<Frame>(); var p=0
        while(p+10<=bytes.size && bytes[p].toInt()!=0) {
            val id=String(bytes,p,4,Charsets.ISO_8859_1)
            require(id.matches(Regex("[A-Z0-9]{4}"))) { "Invalid ID3 frame" }
            val n=be(bytes,p+4,4,version==4)
            require(n>0 && n<=bytes.size-p-10) { "Invalid ID3 frame size" }
            val flags=bytes.copyOfRange(p+8,p+10)
            require(flags.all { it.toInt()==0 }) { "Unsupported ID3 frame flags" }
            frames.add(Frame(id,bytes.copyOfRange(p+10,p+10+n),flags)); p+=10+n
        }
        require(bytes.copyOfRange(p,bytes.size).all { it.toInt()==0 }) { "Invalid ID3 padding" }
        return version to frames
    }
    private fun mp3(input: BufferedInputStream,out: OutputStream,change: TagChanges): String {
        val (version,old)=mp3Header(input)
        val remove=change.fields.keys.flatMap { f -> if(f==TagField.YEAR) listOf("TYER","TDRC") else listOf(f.id3) }.toSet()
        val frames=old.filterNot { it.id in remove || (it.id=="APIC" && change.cover!=CoverMode.KEEP) }.toMutableList()
        change.fields.forEach { (field,value) ->
            if(value.isNotBlank()) {
                val id=if(field==TagField.YEAR && version==4) "TDRC" else field.id3
                val body=if(version==4) byteArrayOf(3)+value.toByteArray(Charsets.UTF_8) else byteArrayOf(1)+value.toByteArray(Charsets.UTF_16)
                frames.add(Frame(id,body,byteArrayOf(0,0)))
            }
        }
        if(change.cover==CoverMode.REPLACE) {
            val art=requireNotNull(change.image)
            frames.add(Frame("APIC",byteArrayOf(0)+ascii(art.mime)+byteArrayOf(0,3,0)+art.bytes,byteArrayOf(0,0)))
        }
        val tag=ByteArrayOutputStream()
        frames.forEach { f ->
            require(tag.size().toLong()+10+f.body.size<=MAX)
            tag.write(ascii(f.id)); tag.write(number(f.body.size,4,version==4)); tag.write(f.flags); tag.write(f.body)
        }
        out.write(ascii("ID3"));out.write(byteArrayOf(version.toByte(),0,0));out.write(number(tag.size(),4,true));tag.writeTo(out)
        return out.payload(input)
    }
    private fun flacHeader(input: InputStream): List<Block> {
        require(String(input.exact(4),Charsets.ISO_8859_1)=="fLaC") { "Not native FLAC" }
        val blocks=mutableListOf<Block>();var size=0L
        do {
            val h=input.exact(4);val type=h[0].toInt() and 127;val n=be(h,1,3)
            size+=n+4;require(size<=MAX && type<=126) { "Unsupported FLAC metadata" }
            blocks.add(Block(type,input.exact(n)))
            val last=(h[0].toInt() and 128)!=0
            if(last) break
        } while(true)
        require(blocks.firstOrNull()?.let { it.type==0 && it.body.size==34 }==true)
        require(blocks.count { it.type==4 }<=1) { "Multiple comment blocks are unsupported" }
        return blocks
    }
    private fun comments(old: ByteArray?,change: TagChanges): ByteArray {
        val vendor: ByteArray
        val values=mutableListOf<ByteArray>()
        if(old!=null) {
            val b=ByteBuffer.wrap(old).order(ByteOrder.LITTLE_ENDIAN)
            fun part(): ByteArray { val n=b.int;require(n>=0 && n<=b.remaining());return ByteArray(n).also { b.get(it) } }
            vendor=part();val count=b.int;require(count in 0..100000)
            repeat(count) { values.add(part()) }
            require(!b.hasRemaining()) { "Invalid Vorbis comment" }
        } else vendor="NEXUS Audio".toByteArray()
        val keys=change.fields.keys.flatMap { f -> when(f) {
            TagField.TRACK -> listOf("TRACKNUMBER","TRACKTOTAL","TOTALTRACKS")
            TagField.DISC -> listOf("DISCNUMBER","DISCTOTAL","TOTALDISCS")
            TagField.YEAR -> listOf("DATE","YEAR")
            TagField.ALBUM_ARTIST -> listOf("ALBUMARTIST","ALBUM ARTIST")
            else -> listOf(f.flac)
        }}.toSet()
        values.removeAll { String(it,Charsets.UTF_8).substringBefore('=').uppercase(java.util.Locale.ROOT) in keys }
        fun add(k:String,v:String) { if(v.isNotBlank()) values.add("$k=$v".toByteArray(Charsets.UTF_8)) }
        change.fields.forEach { (f,v) ->
            if(f==TagField.TRACK || f==TagField.DISC) {
                add(f.flac,v.substringBefore('/'));add(if(f==TagField.TRACK)"TRACKTOTAL" else "DISCTOTAL",v.substringAfter('/',""))
            } else add(f.flac,v)
        }
        val out=ByteArrayOutputStream()
        fun int(n:Int) { out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()) }
        fun part(a:ByteArray) { require(out.size().toLong()+4+a.size<=MAX);int(a.size);out.write(a) }
        part(vendor);int(values.size);values.forEach(::part)
        return out.toByteArray()
    }
    private fun picture(art:CoverData): ByteArray {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            val mime=ascii(art.mime)
            out.writeInt(3);out.writeInt(mime.size);out.write(mime);out.writeInt(0)
            out.writeInt(art.width);out.writeInt(art.height);out.writeInt(0);out.writeInt(0)
            out.writeInt(art.bytes.size);out.write(art.bytes)
        }
        return bytes.toByteArray()
    }
    private fun flac(input: InputStream,out: OutputStream,change: TagChanges): String {
        val old=flacHeader(input)
        val blocks=old.filterNot { (it.type==4 && change.fields.isNotEmpty()) || (it.type==6 && change.cover!=CoverMode.KEEP) }.toMutableList()
        if(change.fields.isNotEmpty()) blocks.add(Block(4,comments(old.firstOrNull { it.type==4 }?.body,change)))
        if(change.cover==CoverMode.REPLACE) blocks.add(Block(6,picture(requireNotNull(change.image))))
        out.write(ascii("fLaC"))
        blocks.forEachIndexed { i,b ->
            require(b.body.size<=0xffffff)
            out.write(b.type or if(i==blocks.lastIndex)128 else 0);out.write(number(b.body.size,3));out.write(b.body)
        }
        return out.payload(input)
    }
    fun rewrite(source: File,dest: File,ext: String,changes: TagChanges): String {
        require(source.canonicalFile!=dest.canonicalFile)
        require(validateTags(changes.fields)==null)
        return source.inputStream().buffered().use { input -> dest.outputStream().buffered().use { out ->
            when(ext) { "mp3" -> mp3(input,out,changes); "flac" -> flac(input,out,changes); else -> error("Unsupported tag format") }
        }}
    }
    fun payloadHash(file: File,ext: String): String = file.inputStream().buffered().use { input ->
        when(ext) { "mp3" -> mp3Header(input); "flac" -> flacHeader(input); else -> error("Unsupported format") }
        object:OutputStream() { override fun write(b:Int)=Unit; override fun write(b:ByteArray,off:Int,len:Int)=Unit }.payload(input)
    }
}
