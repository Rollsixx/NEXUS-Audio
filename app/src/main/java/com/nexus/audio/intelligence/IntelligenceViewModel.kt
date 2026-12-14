package com.nexus.audio.intelligence

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.audio.library.LibraryTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.*

data class IntelligenceState(val features:Map<String,MusicAnalysis> = emptyMap(),val loading:Boolean=true,
    val running:Boolean=false,val done:Int=0,val total:Int=0,val current:String="",val failures:List<String> = emptyList(),val message:String?=null)
class IntelligenceViewModel(private val app:Application):AndroidViewModel(app){
    private val store=AnalysisStore(app)
    private val mutable=MutableStateFlow(IntelligenceState())
    val state=mutable.asStateFlow()
    private var job:Job?=null
    private val failedUris=mutableSetOf<String>()
    init{viewModelScope.launch{
        try{val data=withContext(Dispatchers.IO){store.read()};mutable.update{it.copy(features=data,loading=false)}}
        catch(e:CancellationException){throw e}
        catch(e:Exception){mutable.update{it.copy(loading=false,message="Unable to load analysis cache")}}
    }}
    fun scan(tracks:List<LibraryTrack>,force:Boolean=false){
        if(mutable.value.loading || job?.isActive==true)return
        val existing=mutable.value.features
        val targets=tracks.distinctBy{it.uri}.filter{force || existing[it.uri]?.matches(it.modifiedSeconds,it.sizeBytes)!=true}.sortedBy{it.uri in failedUris}.take(100)
        if(targets.isEmpty()){mutable.update{it.copy(message="No tracks need analysis")};return}
        mutable.update{it.copy(running=true,done=0,total=targets.size,failures=emptyList(),message=null)}
        job=viewModelScope.launch{
            try{
                for(t in targets){
                    ensureActive()
                    mutable.update{it.copy(current=t.title)}
                    try{
                        val a=withContext(Dispatchers.IO){analyzeTrack(app,t).also{store.put(it)}}
                        failedUris.remove(t.uri)
                        mutable.update{it.copy(features=it.features+(a.uri to a))}
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){failedUris.add(t.uri);mutable.update{it.copy(failures=it.failures+(t.title+": "+(e.message ?: "Decode failed")))}}
                    mutable.update{it.copy(done=it.done+1)}
                    yield()
                }
                mutable.update{it.copy(message="Analysis finished")}
            }catch(e:CancellationException){mutable.update{it.copy(message="Analysis stopped; completed results retained")};throw e}
            finally{mutable.update{it.copy(running=false,current="")}}
        }
    }
    fun cancel(){job?.cancel()}
    fun clear(){
        if(mutable.value.running || mutable.value.loading)return
        mutable.update{it.copy(loading=true)}
        viewModelScope.launch{
            try{withContext(Dispatchers.IO){store.clear()};failedUris.clear();mutable.update{it.copy(features=emptyMap(),message="Analysis cache cleared")}}
            catch(e:CancellationException){throw e}
            catch(e:Exception){mutable.update{it.copy(message="Unable to clear cache")}}
            finally{mutable.update{it.copy(loading=false)}}
        }
    }
}
enum class SmartMix(val label:String){ CALM("Lower energy"), ENERGY("Higher energy"), BASS("Bass-heavy"), DYNAMIC("Higher crest factor"), FAST("Upbeat tempo"), SIMILAR("Similar to current track") }
fun smartTracks(tracks:List<LibraryTrack>,features:Map<String,MusicAnalysis>,mix:SmartMix,seed:String?):List<LibraryTrack>{
    val candidates=tracks.distinctBy{it.uri}.mapNotNull{t->features[t.uri]?.takeIf{it.matches(t.modifiedSeconds,t.sizeBytes)}?.let{t to it}}
    val reference=candidates.firstOrNull{it.first.uri==seed}?.second
    fun distance(a:MusicAnalysis,b:MusicAnalysis):Double{
        val tempo=if(a.bpm!=null && b.bpm!=null)abs(a.bpm-b.bpm)/140 else .25
        return abs(a.energy-b.energy)+abs(a.bass-b.bass)+abs(a.mid-b.mid)+abs(a.treble-b.treble)+tempo+
            (if(a.key!=null && b.key!=null && a.key!=b.key).15 else 0.0)
    }
    return when(mix){
        SmartMix.CALM->candidates.sortedBy{it.second.energy}
        SmartMix.ENERGY->candidates.sortedByDescending{it.second.energy}
        SmartMix.BASS->candidates.filter{it.second.bass+it.second.mid+it.second.treble>0}.sortedByDescending{it.second.bass}
        SmartMix.DYNAMIC->candidates.sortedByDescending{it.second.crestDb}
        SmartMix.FAST->candidates.filter{it.second.bpm!=null}.sortedByDescending{it.second.bpm}
        SmartMix.SIMILAR->if(reference==null)emptyList() else candidates.filter{it.first.uri!=seed}.sortedBy{distance(it.second,reference)}
    }.take(50).map{it.first}
}
