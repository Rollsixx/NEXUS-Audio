package com.nexus.audio.metadata

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.audio.library.LibraryTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MetadataState(val busy:Boolean=false,val message:String?=null,val tags:Map<TagField,String> = emptyMap(),val loadedUri:String?=null,val cover:CoverData?=null,val backups:List<MetadataBackup> = emptyList())
class MetadataViewModel(app:Application):AndroidViewModel(app) {
    private val repo=MetadataRepository(app)
    private val mutable=MutableStateFlow(MetadataState())
    val state=mutable.asStateFlow()
    private fun run(operation: suspend ()->Unit) {
        if(mutable.value.busy)return
        mutable.value=mutable.value.copy(busy=true,message=null)
        viewModelScope.launch {
            try { operation() }
            catch(e:CancellationException){throw e}
            catch(e:Exception){mutable.value=mutable.value.copy(message=e.message ?: "Metadata operation failed")}
            finally { mutable.value=mutable.value.copy(busy=false) }
        }
    }
    fun read(track:LibraryTrack?)=run {
        mutable.value=mutable.value.copy(tags=emptyMap(),loadedUri=null,cover=null)
        val tags=withContext(Dispatchers.IO){track?.let(repo::read).orEmpty()}
        mutable.value=mutable.value.copy(tags=tags,loadedUri=track?.uri,cover=null)
    }
    fun loadCover(uri:Uri)=run { mutable.value=mutable.value.copy(cover=null); val cover=withContext(Dispatchers.IO){repo.artwork(uri)};mutable.value=mutable.value.copy(cover=cover) }
    fun save(tracks:List<LibraryTrack>,changes:TagChanges,name:String?,refresh:()->Unit)=run {
        val results=withContext(Dispatchers.IO) {
            tracks.distinctBy { it.uri }.take(50).map { t ->
                try { repo.editedCopy(t,changes,name.takeIf { tracks.size==1 }); null }
                catch(e:CancellationException){throw e}
                catch(e:Exception){t.fileName+": "+(e.message ?: "failed")}
            }
        }
        refresh()
        val failed=results.filterNotNull()
        mutable.value=mutable.value.copy(message="Saved ${results.size-failed.size}/${results.size} edited copies. Originals unchanged." + if(failed.isNotEmpty()) "\n"+failed.joinToString("\n") else "",backups=withContext(Dispatchers.IO){repo.listBackups()})
    }
    fun rename(track:LibraryTrack,name:String,refresh:()->Unit)=run { withContext(Dispatchers.IO){repo.rename(track,name)};refresh();mutable.value=mutable.value.copy(message="Filename updated") }
    fun backups()=run { mutable.value=mutable.value.copy(backups=withContext(Dispatchers.IO){repo.listBackups()}) }
    fun export(id:String,uri:Uri)=run { withContext(Dispatchers.IO){repo.exportBackup(id,uri)};mutable.value=mutable.value.copy(message="Original backup exported") }
    fun delete(id:String)=run { withContext(Dispatchers.IO){repo.deleteBackup(id)};mutable.value=mutable.value.copy(backups=withContext(Dispatchers.IO){repo.listBackups()},message="Backup removed") }
}
