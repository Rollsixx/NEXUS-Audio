package com.nexus.audio.analytics

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.nexus.audio.playback.sourceUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** All clock operations run on the player's main looper; all database operations are serialized off it. */
@OptIn(UnstableApi::class)
object ListeningRuntime{
    private val worker=Executors.newSingleThreadExecutor()
    private val clock=ListeningClock()
    private lateinit var app:Context
    private lateinit var store:ListeningStore
    private val enabledState=MutableStateFlow(false)
    val enabled=enabledState.asStateFlow()
    private val revisionState=MutableStateFlow(0L)
    val revision=revisionState.asStateFlow()
    private val clearingState=MutableStateFlow(false)
    val clearing=clearingState.asStateFlow()
    private val errorState=MutableStateFlow<String?>(null)
    val error=errorState.asStateFlow()
    @Synchronized fun initialize(context:Context){
        if(::app.isInitialized)return
        app=context.applicationContext
        store=ListeningStore(app)
        enabledState.value=app.getSharedPreferences("nexus_listening_privacy",0).getBoolean("enabled",false)
    }
    @Synchronized fun setEnabled(value:Boolean){
        if(enabledState.value==value || clearingState.value)return
        clock.reset()
        enabledState.value=value
        app.getSharedPreferences("nexus_listening_privacy",0).edit().putBoolean("enabled",value).apply()
    }
    @Synchronized fun observe(player:Player,transition:Transition=Transition.NONE){
        if(!enabledState.value)return
        val item=player.currentMediaItem
        val uri=item?.sourceUri()
        val track=if(item!=null && uri!=null && Uri.parse(uri).scheme=="content"){
            val m=player.mediaMetadata
            ListeningTrack(item.mediaId,uri,m.title?.toString()?.take(512)?.ifBlank{"Unknown title"} ?: "Unknown title",
                m.artist?.toString()?.take(512).orEmpty(),m.albumTitle?.toString()?.take(512).orEmpty(),player.duration)
        }else null
        write(clock.observe(track,player.isPlaying,SystemClock.elapsedRealtime(),System.currentTimeMillis(),ZoneId.systemDefault(),transition))
    }
    @Synchronized fun finish(){
        if(enabledState.value)write(clock.observe(null,false,SystemClock.elapsedRealtime(),System.currentTimeMillis(),ZoneId.systemDefault()))
        clock.reset()
    }
    private fun write(slices:List<ListeningSlice>){
        if(slices.isEmpty())return
        worker.execute{
            try{store.record(slices);revisionState.value=revisionState.value+1}
            catch(e:Exception){errorState.value="Some listening history could not be saved: "+(e.message ?: "storage error")}
        }
    }
    private suspend fun <T> onWorker(task:()->T):T=suspendCancellableCoroutine{continuation->
        worker.execute{
            if(!continuation.isActive)return@execute
            try{val value=task();if(continuation.isActive)continuation.resume(value)}
            catch(e:Exception){if(continuation.isActive)continuation.resumeWithException(e)}
        }
    }
    suspend fun summary(period:ListeningPeriod):ListeningSummary=onWorker{store.summary(period,LocalDate.now())}
    suspend fun export(uri:Uri,json:Boolean)=onWorker{store.export(uri,json)}
    /** Reset the clock and enqueue deletion before future observations can write. */
    @Synchronized fun clear(){
        if(clearingState.value)return
        clock.reset()
        clearingState.value=true
        worker.execute{
            try{store.clear();errorState.value=null;revisionState.value=revisionState.value+1}
            catch(e:Exception){errorState.value="History deletion failed: "+(e.message ?: "storage error");revisionState.value=revisionState.value+1}
            finally{clearingState.value=false}
        }
    }
}
