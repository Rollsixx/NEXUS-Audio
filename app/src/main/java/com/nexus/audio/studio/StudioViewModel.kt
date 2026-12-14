package com.nexus.audio.studio

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.audio.intelligence.decodeTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class StudioNote(val id:String,val uri:String,val position:Long,val text:String)
data class StudioState(val report:StudioReport?=null,val reportUri:String?=null,val reportTitle:String="",val busy:Boolean=false,
    val message:String?=null,val notes:List<StudioNote> = emptyList())
class StudioViewModel(private val app:Application):AndroidViewModel(app){
    private val prefs=app.getSharedPreferences("nexus_studio_notes",0)
    private val mutable=MutableStateFlow(StudioState(notes=readNotes()))
    val state=mutable.asStateFlow()
    private var job:Job?=null
    private fun readNotes():List<StudioNote> = runCatching{
        val array=JSONArray(prefs.getString("notes","[]") ?: "[]")
        List(array.length().coerceAtMost(2000)){i->val j=array.getJSONObject(i);StudioNote(j.getString("id"),j.getString("uri"),j.getLong("positionMs"),j.getString("text"))}
    }.getOrDefault(emptyList())
    private fun jsonNotes(notes:List<StudioNote>)=JSONArray().apply{notes.forEach{n->put(JSONObject().put("id",n.id).put("uri",n.uri).put("positionMs",n.position).put("text",n.text))}}
    private fun save(notes:List<StudioNote>){
        prefs.edit().putString("notes",jsonNotes(notes).toString()).apply()
        mutable.update{it.copy(notes=notes)}
    }
    fun addNote(uri:String,position:Long,text:String){
        val clean=text.trim().take(1000)
        if(clean.isEmpty())return
        if(mutable.value.notes.size>=2000){mutable.update{it.copy(message="Note limit reached (2000)")};return}
        save(mutable.value.notes+StudioNote(UUID.randomUUID().toString(),uri,position.coerceAtLeast(0),clean))
    }
    fun deleteNote(id:String)=save(mutable.value.notes.filterNot{it.id==id})
    fun analyze(uri:String,title:String){
        if(mutable.value.busy)return
        mutable.update{it.copy(report=null,reportUri=uri,reportTitle=title,busy=true,message=null)}
        job=viewModelScope.launch{
            try{
                val report=withContext(Dispatchers.IO){
                    var accumulator:StudioAccumulator?=null
                    decodeTrack(app,uri){rate,channels,frame->
                        val a=accumulator ?: StudioAccumulator(rate,channels).also{accumulator=it}
                        a.add(frame)
                    }
                    requireNotNull(accumulator).finish()
                }
                mutable.update{it.copy(report=report,message="Analysis complete")}
            }catch(e:CancellationException){mutable.update{it.copy(message="Analysis cancelled")};throw e}
            catch(e:Exception){mutable.update{it.copy(message=e.message ?: "Analysis failed")}}
            finally{mutable.update{it.copy(busy=false)}}
        }
    }
    fun cancel(){job?.cancel()}
    fun export(uri:Uri){
        val s=mutable.value;val report=s.report ?: return
        if(s.busy)return
        mutable.update{it.copy(busy=true,message=null)}
        job=viewModelScope.launch{
            try{
                withContext(Dispatchers.IO){
                    val data=JSONObject().put("version",1).put("title",s.reportTitle).put("secondsAnalyzed",report.seconds)
                        .put("sampleRate",report.rate).put("channels",report.channels).put("rmsDbfs",report.rms)
                        .put("samplePeakDbfs",report.peak).put("truePeakEstimateDbtp",report.truePeakEstimate)
                        .put("loudnessEstimateLufs",report.loudnessEstimate ?: JSONObject.NULL)
                        .put("stereoCorrelation",report.correlation ?: JSONObject.NULL).put("monoFoldLossDb",report.monoLossDb ?: JSONObject.NULL)
                        .put("waveformHalfSecondPeaks",JSONArray(report.waveform.map{it.toDouble()}))
                        .put("notes",jsonNotes(s.notes.filter{it.uri==s.reportUri}).let{array->
                            JSONArray().apply{for(i in 0 until array.length())put(array.getJSONObject(i).apply{remove("uri")})}
                        })
                        .put("limitations","First 120 seconds at most; approximate K-weighting and gated LUFS, cubic-interpolated true peak; not standards-certified. Source decoded PCM, not hardware output.")
                    requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use{it.write(data.toString(2))}
                }
                mutable.update{it.copy(message="Report exported")}
            }catch(e:CancellationException){throw e}
            catch(e:Exception){mutable.update{it.copy(message=e.message ?: "Export failed")}}
            finally{mutable.update{it.copy(busy=false)}}
        }
    }
}
