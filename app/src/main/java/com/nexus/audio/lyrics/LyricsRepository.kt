package com.nexus.audio.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import org.json.JSONObject

internal data class StoredLyrics(val text: String, val source: String, val offset: Long = 0)
internal class LyricsRepository(private val context: Context) {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("nexus_lyrics", 0)
    private fun key(uri: String) = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun file(uri: String): AtomicFile = AtomicFile(File(File(context.filesDir,"lyrics").apply { mkdirs() }, key(uri)+".json"))
    fun load(uri: String): StoredLyrics? = runCatching {
        val json = JSONObject(file(uri).readFully().toString(Charsets.UTF_8))
        StoredLyrics(json.getString("text"),json.getString("source"),offset(uri))
    }.getOrNull()
    fun offset(uri: String): Long = prefs.getLong(key(uri),0)
    fun setOffset(uri: String,value: Long) { prefs.edit().putLong(key(uri),value.coerceIn(-30000,30000)).apply() }
    fun save(uri: String,value: StoredLyrics) {
        val target = file(uri)
        val out = target.startWrite()
        try {
            out.write(JSONObject().put("text",value.text).put("source",value.source).toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(out)
        } catch(e: Exception) { target.failWrite(out); throw e }
    }
    fun clear(uri: String) { file(uri).delete(); setOffset(uri,0) }
    private fun read(input: InputStream): String {
        val out=java.io.ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true) {
            val n=input.read(buffer)
            if(n<0) break
            require(out.size()+n<=1024*1024) { "Lyrics exceed 1 MiB" }
            out.write(buffer,0,n)
        }
        val a=out.toByteArray()
        return when {
            a.size>=2 && ((a[0].toInt() and 255)==255 && (a[1].toInt() and 255)==254 || (a[0].toInt() and 255)==254 && (a[1].toInt() and 255)==255) -> a.toString(Charsets.UTF_16)
            else -> a.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }
    fun import(uri: Uri): String = requireNotNull(resolver.openInputStream(uri)).use(::read).also { require(LyricsParser.parse(it).lines.isNotEmpty()) { "Empty lyrics" } }
    private fun name(uri: Uri): String? = runCatching {
        resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
    fun folderMatch(source: String, folder: Uri): StoredLyrics? {
        val stem=name(Uri.parse(source))?.substringBeforeLast('.') ?: return null
        val parent=DocumentsContract.getTreeDocumentId(folder)
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(folder,parent)
        val candidates=mutableListOf<Pair<String,String>>()
        resolver.query(children,arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use { c ->
            while(c.moveToNext()) {
                val n=c.getString(1) ?: continue
                if(n.equals("$stem.lrc",true) || n.equals("$stem.txt",true)) candidates.add(c.getString(0) to n)
            }
        }
        for((id,n) in candidates.sortedBy { if(it.second.endsWith(".lrc",true)) 0 else 1 }) {
            val text=runCatching { import(DocumentsContract.buildDocumentUriUsingTree(folder,id)) }.getOrNull() ?: continue
            return StoredLyrics(text,"Folder: $n",offset(source))
        }
        return null
    }
    fun discover(source: String): StoredLyrics? {
        val uri=Uri.parse(source)
        if(uri.authority=="media") {
            val sidecar=runCatching {
                val info=resolver.query(uri,arrayOf("relative_path","volume_name","_display_name"),null,null,null)?.use { c ->
                    if(c.moveToFirst()) Triple(c.getString(0),c.getString(1),c.getString(2)) else null
                } ?: return@runCatching null
                val stem=info.third?.substringBeforeLast('.') ?: return@runCatching null
                val volume=info.second ?: return@runCatching null
                val path=info.first ?: return@runCatching null
                val base=MediaStore.Files.getContentUri(volume)
                for(ext in listOf("lrc","txt")) {
                    val n="$stem.$ext"
                    val id=resolver.query(base,arrayOf("_id"),"relative_path=? AND _display_name=?",arrayOf(path,n),null)?.use { c ->
                        if(c.moveToFirst()) c.getLong(0) else null
                    } ?: continue
                    val text=runCatching { import(android.content.ContentUris.withAppendedId(base,id)) }.getOrNull() ?: continue
                    return@runCatching StoredLyrics(text,"Sidecar: $n",offset(source))
                }
                null
            }.getOrNull()
            if(sidecar!=null) return sidecar
        }
        val embedded=runCatching { resolver.openInputStream(uri)?.buffered()?.use(EmbeddedLyrics::extract) }.getOrNull()
        return embedded?.takeIf { LyricsParser.parse(it).lines.isNotEmpty() }?.let { StoredLyrics(it,"Embedded lyrics",offset(source)) }
    }
}
