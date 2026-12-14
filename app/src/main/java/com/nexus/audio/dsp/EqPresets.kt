package com.nexus.audio.dsp

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class EqPreset(val id:String,val name:String,val eq:EqSettings)
internal object EqJson {
    private fun encodeBands(bands:List<EqBand>)=JSONArray().apply { bands.forEach { b ->
        put(JSONObject().put("type",b.type.name).put("frequency",b.frequency.toDouble())
            .put("gainDb",b.gainDb.toDouble()).put("q",b.q.toDouble()).put("enabled",b.enabled))
    } }
    fun encode(eq:EqSettings):JSONObject {
        val s=eq.sanitized()
        return JSONObject().put("version",1).put("enabled",s.enabled).put("mode",s.mode.name)
            .put("graphic10",encodeBands(s.graphic10)).put("graphic31",encodeBands(s.graphic31))
            .put("parametric",encodeBands(s.parametric))
    }
    fun decode(json:JSONObject):EqSettings {
        require(json.getInt("version")==1) { "Unsupported EQ preset version" }
        fun bands(key:String,max:Int,exact:Boolean=false):List<EqBand> {
            val a=json.getJSONArray(key)
            require(a.length()<=max && (!exact || a.length()==max)) { "Invalid band count" }
            return List(a.length()){i->
                val b=a.getJSONObject(i)
                val frequency=b.getDouble("frequency").toFloat()
                val gain=b.getDouble("gainDb").toFloat()
                val q=b.getDouble("q").toFloat()
                require(frequency.isFinite() && frequency in 20f..20000f && gain.isFinite() && gain in -15f..15f && q.isFinite() && q in .1f..10f) { "Band parameters out of range" }
                EqBand(FilterType.valueOf(b.getString("type")),frequency,gain,q,b.getBoolean("enabled"))
            }
        }
        return EqSettings(json.getBoolean("enabled"),EqMode.valueOf(json.getString("mode")),
            bands("graphic10",10,true),bands("graphic31",31,true),bands("parametric",16)).sanitized()
    }
}
internal class EqPresetStore(private val context:Context) {
    private val prefs=context.getSharedPreferences("nexus_eq_presets",Context.MODE_PRIVATE)
    fun list():List<EqPreset> = runCatching {
        val array=JSONArray(prefs.getString("presets","[]") ?: "[]")
        List(array.length().coerceAtMost(100)){i->
            val p=array.getJSONObject(i)
            EqPreset(p.getString("id"),p.getString("name"),EqJson.decode(p.getJSONObject("eq")))
        }
    }.getOrDefault(emptyList())
    private fun write(values:List<EqPreset>) {
        require(values.size<=100) { "Preset limit is 100" }
        val array=JSONArray()
        values.forEach { p -> array.put(JSONObject().put("id",p.id).put("name",p.name).put("eq",EqJson.encode(p.eq))) }
        prefs.edit().putString("presets",array.toString()).apply()
    }
    private fun name(value:String):String=value.trim().take(80).also { require(it.isNotBlank()) { "Enter a preset name" } }
    fun save(title:String,eq:EqSettings):List<EqPreset> {
        val values=list()+EqPreset(UUID.randomUUID().toString(),name(title),eq.sanitized())
        write(values);return values
    }
    fun rename(id:String,title:String):List<EqPreset> {
        val values=list().map { if(it.id==id)it.copy(name=name(title)) else it }
        write(values);return values
    }
    fun remove(id:String):List<EqPreset> {val values=list().filterNot { it.id==id };write(values);return values}
    fun import(uri:Uri):List<EqPreset> {
        val bytes=requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
            while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=128*1024) { "Preset file exceeds 128 KiB" };out.write(buffer,0,n)}
            out.toByteArray()
        }
        val json=JSONObject(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
        require(json.getString("format")=="nexus-eq") { "Not a NEXUS EQ preset" }
        return save(json.getString("name"),EqJson.decode(json.getJSONObject("eq")))
    }
    fun export(uri:Uri,preset:EqPreset) {
        val json=JSONObject().put("format","nexus-eq").put("name",preset.name).put("eq",EqJson.encode(preset.eq))
        requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use { it.write(json.toString(2)) }
    }
}
