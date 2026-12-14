package com.nexus.audio.backup

import android.app.Application
import android.content.Context
import android.util.AtomicFile
import java.io.File

data class StorageUsage(val name:String,val bytes:Long)
object BackupRuntime{
    private fun pending(c:Context)=File(c.noBackupFilesDir,"nexus-restore.pending")
    private fun rollback(c:Context)=File(c.noBackupFilesDir,"nexus-restore.rollback")
    private fun outcome(c:Context)=c.getSharedPreferences("nexus_restore_outcome",0)
    fun notice(c:Context):String?=outcome(c).getString("message",null)
    fun dismissNotice(c:Context){outcome(c).edit().remove("message").apply()}
    fun hasPending(c:Context)=pending(c).exists() || File(pending(c).path+".bak").exists()
    internal fun stage(c:Context,groups:Map<BackupGroup,org.json.JSONObject>){
        check(!hasPending(c)){"A restore is already pending. Restart first."}
        BackupRepository(c).validate(groups)
        atomicWrite(pending(c),BackupFormat.encode(groups))
    }
    fun cancelPending(c:Context){
        check(!rollback(c).exists()){"Recovery is pending; restart to recover."}
        AtomicFile(pending(c)).delete()
    }
    private fun read(file:File)=AtomicFile(file).openRead().use{BackupFormat.decode(readBounded(it,MAX_BACKUP_BYTES))}
    /** Only called by Application before any app-owned stores or playback service initialize. */
    internal fun recover(c:Context):Boolean{
        if(!hasPending(c)){AtomicFile(rollback(c)).delete();return true}
        val repo=BackupRepository(c)
        val old=rollback(c)
        try{
            val desired=read(pending(c));repo.validate(desired)
            if(!old.exists()){
                val original=repo.snapshot(desired.keys);repo.validate(original)
                atomicWrite(old,BackupFormat.encode(original))
            }
            repo.apply(desired)
            // Reset/rebuild derived library cache when library settings are replaced.
            if(BackupGroup.SETTINGS in desired)c.deleteDatabase("nexus_library.db")
            AtomicFile(pending(c)).delete()
            AtomicFile(old).delete()
            outcome(c).edit().putString("message","Selected data restored. Check local file access and audio settings.").commit()
            return true
        }catch(e:Exception){
            if(old.exists()){
                try{repo.apply(read(old))}
                catch(recovery:Exception){
                    outcome(c).edit().putString("message","Restore recovery failed. Original rollback is retained. Free storage and restart.").commit()
                    return false
                }
            }
            AtomicFile(pending(c)).delete()
            AtomicFile(old).delete()
            outcome(c).edit().putString("message","Restore did not complete; previous data retained: "+(e.message ?: "storage error")).commit()
            return true
        }
    }
    fun storage(c:Context):List<StorageUsage>{
        fun size(f:File):Long=if(f.isFile)f.length() else f.listFiles().orEmpty().sumOf{size(it)}
        val db=File(c.applicationInfo.dataDir,"databases")
        val prefs=File(c.applicationInfo.dataDir,"shared_prefs")
        return listOf(StorageUsage("Databases and indexes",size(db)),StorageUsage("Preferences",size(prefs)),
            StorageUsage("Imported lyrics",size(File(c.filesDir,"lyrics"))),
            StorageUsage("Original audio safety copies",size(File(c.filesDir,"metadata_backups"))),
            StorageUsage("Temporary cache",size(c.cacheDir)),StorageUsage("Pending restore and rollback",size(pending(c))+size(rollback(c))))
    }
}
class NexusApplication:Application(){
    override fun onTrimMemory(level:Int){super.onTrimMemory(level);com.nexus.audio.library.ArtworkLoader.trim(level)}
    override fun onLowMemory(){super.onLowMemory();com.nexus.audio.library.ArtworkLoader.trim(80)}
    override fun onCreate(){
        super.onCreate()
        // A failed rollback must not expose partially restored data to live stores.
        if(!BackupRuntime.recover(this))throw IllegalStateException("NEXUS backup recovery incomplete; restart after freeing storage")
    }
}
