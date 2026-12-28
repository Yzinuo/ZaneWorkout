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
// An observation is a description of movement, never a diagnosis of the muscle involved.
enum class Observation(val label:String) { YES("有"), NO("没有"), UNKNOWN("没看清") }
data class Reading(val source:String,val section:String,val locator:String,val scope:String,val summary:String,val anchor:String){
    val reference get()="《"+source.removeSuffix(".pdf")+"》 · "+locator+" · "+section
}
private fun JSONObject.reading()=Reading(getString("source"),getString("section"),getString("locator"),
    getString("scope"),getString("summary"),getString("anchor"))
data class LessonStep(val title:String,val body:String)
private fun JSONArray.steps()=List(length()){i->getJSONObject(i).run{
    LessonStep(getString("title"),getString("body"))
}}
data class Fault(val label:String,val why:String,val cue:String,val check:String,val muscles:List<String>,val proof:Proof) {
    fun binding(base:Binding,nodes:Map<Int,Node>):Binding {
        val ids=nodes.values.filter { it.zh in muscles }.map { it.id }
        if(ids.toSet()==base.compensation.toSet())return base
        val back=muscles.any{it.startsWith("臀") || it.startsWith("斜方") || it.startsWith("腰髂") ||
            it.startsWith("股二头") || it.startsWith("肱三头") || it.startsWith("背阔")}
        return base.copy(compensation=ids,compare=CameraPreset(if(back)150 else 25, emptyList()))
    }
}
private fun JSONArray.faults()=List(length()){i->getJSONObject(i).run{
    Fault(getString("label"),getString("why"),getString("cue"),getString("check"),getJSONArray("muscles").strings(),
        getJSONObject("proof").run{Proof(getString("key"),getString("page"),getString("excerpt"))})
}}
data class Lesson(val setup:String,val move:String,val reason:String,val variation:String,
                  val question:String,val change:String,val stable:String,val warmup:String,
                  val cycle:String,val mistake:String,val check:String,val reading:Reading,val progression:Reading,
                  val steps:List<LessonStep>,val faults:List<Fault>){
    fun response(observation:Observation)=when(observation){
        Observation.YES -> change
        Observation.NO -> stable
        Observation.UNKNOWN -> "先看起点和发力位，再慢放对照。仅凭酸胀感无法判断代偿。"
    }
}
fun Exercise.evidenceFor(fault:Fault?):List<Proof> =
    if(fault==null)proofs else (listOf(fault.proof)+proofs.filter{it.key==joint}).distinctBy{it.key}

data class Exercise(val fig: String, val zh: String, val en: String, val region: String, val joint: String,
                    val page: String, val error: String, val roles: Map<String,Binding>,
                    val direction:String,val verified:List<String>,val proofs:List<Proof>,val lesson:Lesson,val motion:Motion?,
                    val motionFig:String = fig,
                    val biomechanics:BiomechanicsSpec? = null,
                    val isCustomAi:Boolean = false)

fun Exercise.resolvedBiomechanics(nodes:Map<Int,Node>, sex:String = "Male"):BiomechanicsSpec {
    if (biomechanics != null) return biomechanics
    val primeIds = roles[sex]?.prime.orEmpty()
    val primeSummary = if (primeIds.isNotEmpty() && primeIds.all { it in nodes }) {
        nodes.summary(primeIds)
    } else ""
    return BiomechanicsCatalog.forExercise(fig, zh, joint, direction, primeSummary)
}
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
    val lessons=JSONObject(read("lessons"))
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
            lessons.getJSONObject(e.getString("fig")).run {
                require(getString("name")==e.getString("zh"))
                Lesson(getString("setup"),getString("move"),getString("reason"),getString("variation"),
                    getString("question"),getString("change"),getString("stable"),getString("warmup"),
                    getString("cycle"),getString("mistake"),getString("check"),
                    getJSONObject("reading").reading(),getJSONObject("progression").reading(),
                    getJSONArray("steps").steps(),getJSONArray("faults").faults())
            },
            motions.optJSONObject(e.getString("fig"))?.takeIf{it.optString("name")==e.getString("zh")}?.run {
                Motion(getDouble("x"),getDouble("y"),getDouble("z"),getDouble("yaw"),getDouble("pitch"),getDouble("size"),getString("prop"))
            })
    }, nodes)
}
