package com.nexus.audio.lyrics

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LyricsState(val uri: String? = null, val lyrics: Lyrics? = null, val source: String = "", val offsetMs: Long = 0, val loading: Boolean = false, val error: String? = null)
class LyricsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo=LyricsRepository(app)
    private val mutable=MutableStateFlow(LyricsState())
    val state=mutable.asStateFlow()
    private var job: Job?=null
    private fun updateFor(uri: String, operation: () -> StoredLyrics?) {
        job?.cancel()
        mutable.value=LyricsState(uri=uri,loading=true)
        job=viewModelScope.launch {
            try {
                val result=withContext(Dispatchers.IO) { operation() }
                if(mutable.value.uri==uri) mutable.value=LyricsState(uri,result?.let { LyricsParser.parse(it.text) },result?.source.orEmpty(),result?.offset ?: 0)
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { if(mutable.value.uri==uri) mutable.value=LyricsState(uri=uri,error=e.message ?: "Lyrics operation failed") }
        }
    }
    fun select(uri: String?) {
        if(mutable.value.uri==uri) return
        if(uri==null) { job?.cancel(); mutable.value=LyricsState(); return }
        updateFor(uri) { repo.load(uri) ?: repo.discover(uri) }
    }
    fun importFile(target: String, file: Uri) = updateFor(target) {
        StoredLyrics(repo.import(file),"Imported file",repo.offset(target)).also { repo.save(target,it) }
    }
    fun findFolder(target: String, folder: Uri) = updateFor(target) {
        val result=repo.folderMatch(target,folder) ?: error("No matching .lrc or .txt file in the selected folder")
        result.also { repo.save(target,it) }
    }
    fun reset(uri: String) = updateFor(uri) { repo.clear(uri); repo.discover(uri) }
    fun adjust(delta: Long) {
        val s=mutable.value
        val uri=s.uri ?: return
        val value=(s.offsetMs+delta).coerceIn(-30000,30000)
        repo.setOffset(uri,value); mutable.value=s.copy(offsetMs=value)
    }
}
