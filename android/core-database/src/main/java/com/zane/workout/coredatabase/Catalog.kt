package com.zane.workout.coredatabase

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

data class Node(val id: Int, val zh: String, val en: String, val x: Double, val y: Double, val z: Double,
                val origin: String, val insertion: String, val function: String)
data class CameraPreset(val yaw:Int,val fade:List<Int>)
data class Binding(val prime: List<Int>, val synergist: List<Int>, val stabilizer: List<Int>,
                   val compensation: List<Int>, val rom: List<Int>,val normal:CameraPreset,val compare:CameraPreset,val stretching:Boolean=false,val symptom:Boolean=false)
data class Proof(val key:String,val page:String,val excerpt:String)
data class Motion(val x:Double,val y:Double,val z:Double,val yaw:Double,val pitch:Double,val size:Double,val prop:String)
data class Exercise(val fig: String, val zh: String, val en: String, val region: String, val joint: String,
                    val page: String, val error: String, val roles: Map<String,Binding>,
                    val direction:String,val verified:List<String>,val proofs:List<Proof>,val motion:Motion?)
data class Catalog(val exercises: List<Exercise>, val nodes: Map<String,Map<Int,Node>>)
private fun JSONArray.strings() = List(length()) { getString(it) }
private fun JSONObject.ids(k: String) = getJSONArray(k).run { List(length()) { getInt(it) } }

fun loadCatalog(assets: AssetManager): Catalog {
    fun read(name: String) = assets.open("$name.json").bufferedReader().use { it.readText() }
    val anatomy = JSONObject(read("anatomy_nodes"))
    val notes = anatomy.getJSONObject("attachments")
    val nodes = listOf("Male","Female").associateWith { sex ->
        val all = anatomy.getJSONObject("nodes").getJSONObject(sex)
        all.keys().asSequence().associate { key ->
            val obj = all.getJSONObject(key)
            val xyz = obj.getJSONArray("center")
            val zh = obj.getString("zh")
            val note = notes.optJSONObject(zh)
            key.toInt() to Node(key.toInt(), zh, obj.getString("en"),xyz.getDouble(0),xyz.getDouble(1),xyz.getDouble(2),
                note?.optString("origin").orEmpty(),note?.optString("insertion").orEmpty(),note?.optString("function").orEmpty())
        }
    }
    val cameras=JSONObject(read("cameras"))
    val references=JSONObject(read("book_cues"))
    val motions=runCatching{JSONObject(read("rig/motions"))}.getOrElse{JSONObject()}
    val entries = JSONArray(read("exercises_v1"))
    return Catalog(List(entries.length()) { i ->
        val e = entries.getJSONObject(i)
        val roles = nodes.keys.associateWith { sex ->
            fun camera(mode:String)=cameras.getJSONObject(sex).getJSONObject(e.getString("fig")).getJSONObject(mode).run {
                CameraPreset(getInt("yaw"),ids("fade"))
            }
            e.getJSONObject("roles").getJSONObject(sex).run {
                Binding(ids("prime"),ids("synergist"),ids("stabilizer"),ids("compensation"),ids("rom"),camera("normal"),camera("compare"))
            }
        }
        val source=references.getJSONObject(e.getString("fig"))
        require(source.getString("name")==e.getString("zh"))
        val verified=source.getJSONArray("cues").strings()
        val rows=source.getJSONArray("evidence")
        val proofs=List(rows.length()){ j->rows.getJSONObject(j).run {
            Proof(getString("key"),getString("page"),getString("excerpt"))
        }}
        require(verified.size==3 && verified==e.getJSONArray("cues").strings() && proofs.isNotEmpty())
        Exercise(e.getString("fig"),e.getString("zh"),e.getString("en"),e.getString("region"),
            e.getString("joint"),e.getString("page"),e.getString("error"),roles,e.getString("direction"),verified,proofs,
            motions.optJSONObject(e.getString("fig"))?.takeIf{it.optString("name")==e.getString("zh")}?.run {
                Motion(getDouble("x"),getDouble("y"),getDouble("z"),getDouble("yaw"),getDouble("pitch"),getDouble("size"),getString("prop"))
            })
    }, nodes)
}