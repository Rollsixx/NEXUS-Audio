package com.nexus.audio.dsp

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal object HeadphoneJson {
    fun encode(p:HeadphoneProfile):JSONObject=JSONObject().put("version",1).put("id",p.id).put("name",p.name)
        .put("preamp",p.preampDb.toDouble()).put("bands",JSONArray().apply { p.bands.forEach { b->
            put(JSONObject().put("type",b.type.name).put("frequency",b.frequency.toDouble()).put("gain",b.gainDb.toDouble()).put("q",b.q.toDouble()).put("enabled",b.enabled))
        }}).apply { p.impulse?.let { ir->put("impulse",JSONObject().put("rate",ir.rate)
            .put("left",JSONArray(ir.left.map{it.toDouble()})).put("right",JSONArray(ir.right.map{it.toDouble()}))) } }
    fun decode(j:JSONObject,newId:Boolean=false):HeadphoneProfile {
        require(j.getInt("version")==1){"Unsupported profile version"}
        val a=j.getJSONArray("bands");require(a.length()<=16)
        val bands=List(a.length()){i->val b=a.getJSONObject(i);EqBand(FilterType.valueOf(b.getString("type")),
            b.getDouble("frequency").toFloat(),b.getDouble("gain").toFloat(),b.getDouble("q").toFloat(),b.getBoolean("enabled"))}
        val ir=j.optJSONObject("impulse")?.let { obj->
            fun taps(key:String):List<Float>{val v=obj.getJSONArray(key);require(v.length() in 1..512);return List(v.length()){v.getDouble(it).toFloat()}}
            ImpulseResponse(obj.getInt("rate"),taps("left"),taps("right"))
        }
        return HeadphoneProfile(if(newId)UUID.randomUUID().toString() else j.getString("id"),j.getString("name"),bands,j.getDouble("preamp").toFloat(),ir)
    }
}
object HeadphoneRuntime {
    private val mutable=MutableStateFlow(HeadphoneState())
    val state=mutable.asStateFlow()
    private var initialized=false
    @Synchronized fun initialize(context:Context){
        if(initialized)return
        val p=context.getSharedPreferences("nexus_headphones",0)
        mutable.value=runCatching {
            val a=JSONArray(p.getString("profiles","[]") ?: "[]");require(a.length()<=50)
            val b=JSONObject(p.getString("bindings","{}") ?: "{}")
            HeadphoneState(p.getBoolean("enabled",false),p.getBoolean("automatic",false),p.getBoolean("headroom",true),
                p.getString("selected",null),List(a.length()){HeadphoneJson.decode(a.getJSONObject(it))},
                b.keys().asSequence().associateWith{b.getString(it)})
        }.getOrDefault(HeadphoneState())
        initialized=true
    }
    @Synchronized fun update(context:Context,change:(HeadphoneState)->HeadphoneState){
        initialize(context)
        val next=change(mutable.value);require(next.profiles.size<=50){"Maximum 50 profiles"}
        require(next.profiles.map{it.id}.distinct().size==next.profiles.size)
        val a=JSONArray();next.profiles.forEach{a.put(HeadphoneJson.encode(it))}
        context.getSharedPreferences("nexus_headphones",0).edit().putString("profiles",a.toString())
            .putString("bindings",JSONObject(next.bindings).toString()).putString("selected",next.selected)
            .putBoolean("enabled",next.enabled).putBoolean("automatic",next.automatic).putBoolean("headroom",next.headroom).apply()
        mutable.value=next
    }
    fun save(context:Context,profile:HeadphoneProfile)=update(context){s->
        s.copy(profiles=s.profiles.filterNot{it.id==profile.id}+profile,selected=profile.id)
    }
    fun remove(context:Context,id:String)=update(context){s->s.copy(profiles=s.profiles.filterNot{it.id==id},
        selected=s.selected.takeUnless{it==id},bindings=s.bindings.filterValues{it!=id})}
    fun bind(context:Context,route:String,id:String?)=update(context){s->
        require(id==null || s.profiles.any{it.id==id})
        s.copy(bindings=if(id==null)s.bindings-route else s.bindings+(route to id))
    }
    private fun read(context:Context,uri:Uri,limit:Int):ByteArray= requireNotNull(context.contentResolver.openInputStream(uri)).use { input->
        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=limit){"File exceeds import limit"};out.write(buffer,0,n)}
        out.toByteArray()
    }
    fun importProfile(context:Context,uri:Uri,name:String):HeadphoneProfile {
        val raw=read(context,uri,262144).toString(Charsets.UTF_8).removePrefix("\uFEFF")
        return if(raw.trimStart().startsWith("{"))HeadphoneJson.decode(JSONObject(raw),true)
        else AutoEqText.parse(raw,UUID.randomUUID().toString(),name.trim().take(80).ifBlank{"Imported AutoEQ"})
    }
    fun importImpulse(context:Context,uri:Uri)=ImpulseWav.parse(read(context,uri,262144))
    fun export(context:Context,uri:Uri,profile:HeadphoneProfile){
        requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use{it.write(HeadphoneJson.encode(profile).toString(2))}
    }
}
