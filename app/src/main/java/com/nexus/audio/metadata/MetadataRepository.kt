package com.nexus.audio.metadata

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import com.nexus.audio.library.LibraryTrack
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class MetadataBackup(val id:String,val name:String,val size:Long)
internal class MetadataRepository(private val context:Context) {
    private val resolver=context.contentResolver
    private val backups=File(context.filesDir,"metadata_backups").apply { mkdirs() }
    fun listBackups():List<MetadataBackup> = backups.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".partial") }.sortedByDescending { it.lastModified() }.map { MetadataBackup(it.name,it.name.substringAfter("__"),it.length()) }
    private fun backupFile(id:String):File {
        require('/' !in id && '\\' !in id && id!="." && id!="..")
        return File(backups,id).also { require(it.isFile) }
    }
    fun exportBackup(id:String,uri:Uri) {
        backupFile(id).inputStream().use { input -> requireNotNull(resolver.openOutputStream(uri,"wt")).use { input.copyTo(it) } }
    }
    fun deleteBackup(id:String) { require(backupFile(id).delete()) }
    fun read(track:LibraryTrack):Map<TagField,String> {
        val retriever=MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context,Uri.parse(track.uri))
            fun field(key:Int)=retriever.extractMetadata(key).orEmpty()
            mapOf(TagField.TITLE to field(MediaMetadataRetriever.METADATA_KEY_TITLE),TagField.ARTIST to field(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                TagField.ALBUM to field(MediaMetadataRetriever.METADATA_KEY_ALBUM),TagField.ALBUM_ARTIST to field(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                TagField.GENRE to field(MediaMetadataRetriever.METADATA_KEY_GENRE),TagField.COMPOSER to field(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
                TagField.YEAR to field(MediaMetadataRetriever.METADATA_KEY_YEAR).take(4),TagField.TRACK to field(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                TagField.DISC to field(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER))
        } finally { runCatching { retriever.release() } }
    }
    fun artwork(uri:Uri):CoverData {
        val bytes=requireNotNull(resolver.openInputStream(uri)).use { input ->
            val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
            while(true) { val n=input.read(buf);if(n<0)break;require(out.size()+n<=5*1024*1024) { "Artwork exceeds 5 MiB" };out.write(buf,0,n) }
            out.toByteArray()
        }
        val o=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,o)
        require(o.outWidth in 1..6000 && o.outHeight in 1..6000 && o.outMimeType in listOf("image/jpeg","image/png")) { "Select a JPEG or PNG up to 6000 × 6000" }
        return CoverData(bytes,requireNotNull(o.outMimeType),o.outWidth,o.outHeight)
    }
    private fun hash(input:java.io.InputStream):String {
        val md=MessageDigest.getInstance("SHA-256");val b=ByteArray(65536)
        while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    fun editedCopy(track:LibraryTrack,changes:TagChanges,name:String?):String {
        val ext=track.fileName.substringAfterLast('.',"").lowercase()
        require(ext in listOf("mp3","flac")) { "Embedded tag editing supports MP3 and native FLAC only" }
        require(changes.fields.isNotEmpty() || changes.cover!=CoverMode.KEEP) { "No tag changes selected" }
        val display=safeName(name ?: track.fileName.substringBeforeLast('.')+" (edited)",ext) ?: error("Invalid filename")
        val privateBytes=listBackups().sumOf { it.size }
        require(privateBytes + track.sizeBytes.coerceAtLeast(0) <= 2L*1024*1024*1024) { "Private backup limit is 2 GiB; export or delete older backups" }
        val backupName=UUID.randomUUID().toString()+"__"+(safeName(track.fileName,ext) ?: "original.$ext")
        val partial=File(backups,backupName+".partial");val original=File(backups,backupName)
        val edited=File.createTempFile("nexus-tag-",".$ext",context.cacheDir)
        var output:Uri?=null
        try {
            requireNotNull(resolver.openInputStream(Uri.parse(track.uri))).use { input ->
                java.io.FileOutputStream(partial).use { out ->
                    val buffer=ByteArray(65536);var total=0L
                    while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=512L*1024*1024) { "File exceeds 512 MiB safety limit" };require(privateBytes+total<=2L*1024*1024*1024) { "Private backup limit reached" };out.write(buffer,0,n)}
                    out.fd.sync()
                }
            }
            require(partial.renameTo(original)) { "Could not preserve original backup" }
            val expected=TagWriter.rewrite(original,edited,ext,changes)
            require(TagWriter.payloadHash(edited,ext)==expected) { "Audio payload verification failed" }
            val bytes=edited.inputStream().use(::hash)
            val values=ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,display)
                put(MediaStore.MediaColumns.MIME_TYPE,if(ext=="mp3")"audio/mpeg" else "audio/flac")
                put(MediaStore.MediaColumns.RELATIVE_PATH,"Music/NEXUS Audio/Edited/")
                put(MediaStore.MediaColumns.IS_PENDING,1)
            }
            val uri=requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),values))
            output=uri
            edited.inputStream().use { input -> requireNotNull(resolver.openOutputStream(uri,"wt")).use { input.copyTo(it) } }
            require(requireNotNull(resolver.openInputStream(uri)).use(::hash)==bytes) { "Published file verification failed" }
            require(resolver.update(uri,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)==1)
            output=null
            return runCatching { resolver.query(uri,arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst())it.getString(0) else display } }.getOrNull() ?: display
        } finally {
            output?.let { runCatching { resolver.delete(it,null,null) } }
            partial.delete();edited.delete()
        }
    }
    fun rename(track:LibraryTrack,name:String) {
        val ext=track.fileName.substringAfterLast('.',"")
        require(ext.isNotBlank())
        val safe=safeName(name,ext) ?: error("Invalid filename")
        require(resolver.update(Uri.parse(track.uri),ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME,safe) },null,null)==1) { "Rename was rejected by storage provider" }
    }
}
