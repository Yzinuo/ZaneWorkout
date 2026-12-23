package com.zane.workout.featurecoach

import android.content.Context
import com.zane.workout.coredatabase.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

data class Config(val base:String,val model:String,val token:String,val key:String) {
    companion object {
        const val DEFAULT_CLOUD_URL = BuildConfig.DEFAULT_BACKEND_URL
        const val DEFAULT_SERVICE_TOKEN = BuildConfig.DEFAULT_SERVICE_TOKEN
        private var session:Config?=null
        fun read(context:Context):Config{
            val prefs=context.getSharedPreferences("coach",0)
            session?.let { return it }
            val savedUrl=prefs.getString("url",DEFAULT_CLOUD_URL)!!.ifBlank{DEFAULT_CLOUD_URL}
            val savedToken=prefs.getString("token",DEFAULT_SERVICE_TOKEN)!!
            val resolvedToken=if(savedToken.isBlank() && savedUrl==DEFAULT_CLOUD_URL) DEFAULT_SERVICE_TOKEN else savedToken
            return Config(
                savedUrl,
                prefs.getString("model","")!!,
                resolvedToken,
                prefs.getString("key","")!!
            )
        }
    }
    fun save(context:Context){
        validate()
        context.getSharedPreferences("coach",0).edit()
            .putString("url",base)
            .putString("model",model)
            .putString("token",token)
            .putString("key",key)
            .apply()
        session=this
    }
    fun validate(){
        val u=URI(base)
        require(u.host!=null && u.rawAuthority?.contains('@')==false && u.rawQuery==null && u.rawFragment==null)
        val local=u.host=="127.0.0.1" || u.host=="localhost"
        val parts=u.host.split(".").mapNotNull{it.toIntOrNull()}
        val lan=parts.size==4 && u.host==parts.joinToString(".") && parts.all{it in 0..255} &&
                (parts[0]==10 || parts[0]==192 && parts[1]==168 || parts[0]==172 && parts[1] in 16..31)
        val allowedHttp=u.scheme=="http" && (local || lan || token.isNotBlank())
        require(u.scheme=="https" || allowedHttp)
        require(listOf(token,key,model).all{it.all{c->c.code in 32..126}})
    }
    suspend fun call(path:String,body:JSONObject?=null,readTimeoutMs:Int=30000)=withContext(Dispatchers.IO){
        validate()
        val c=URI(base+path).toURL().openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects=false
            c.connectTimeout=4000
            c.readTimeout=readTimeoutMs
            c.useCaches=false
            if(token.isNotBlank())c.setRequestProperty("X-Service-Token",token)
            if(body!=null){
                c.requestMethod="POST"
                c.doOutput=true
                if(key.isNotBlank())c.setRequestProperty("X-API-Key",key)
                if(model.isNotBlank())c.setRequestProperty("X-Model",model)
                c.setRequestProperty("Content-Type","application/json; charset=utf-8")
                c.outputStream.use{it.write(body.toString().toByteArray())}
            }
            if(c.responseCode in listOf(401,403))throw SecurityException()
            check(c.responseCode==200)
            val json=c.inputStream.bufferedReader().use{reader->
                val buf=CharArray(524288)
                var n=0
                while(n<buf.size){
                    val m=reader.read(buf,n,buf.size-n)
                    if(m<0)break
                    n+=m
                }
                require(n<buf.size)
                JSONObject(String(buf,0,n))
            }
            json to c.getHeaderField("X-Coach-Mode")
        } finally { c.disconnect() }
    }
}

data class RagCitation(val chunkId:Long,val source:String,val section:String,val locator:String,val excerpt:String)
data class RagAnswer(
    val safetyAlert:String?=null,
    val mode:String="local",
    val answer:String="",
    val keyPoints:List<String> = emptyList(),
    val citations:List<RagCitation> = emptyList(),
    val followups:List<String> = emptyList(),
    val workoutDigest:String=""
)
data class SyncResult(val uploaded:Int,val total:Int,val serverTime:String)

suspend fun Config.verifyKey():Pair<Boolean,Int> {
    val (r,_)=call("/v1/llm/verify",JSONObject(),readTimeoutMs=12000)
    return r.optBoolean("valid",false) to r.optInt("http_status",0)
}

suspend fun Config.askRag(question:String,exerciseName:String="",includeHistory:Boolean=true):RagAnswer {
    val body=JSONObject()
        .put("question",question.trim())
        .put("exercise_name",exerciseName)
        .put("include_history",includeHistory)
        .put("limit",8)
    val (r,headerMode)=call("/v1/rag/ask",body,readTimeoutMs=35000)
    val alert=if(r.has("safety_alert") && !r.isNull("safety_alert")) r.optString("safety_alert").takeIf{it.isNotBlank()} else null
    val mode=r.optString("mode").ifBlank{headerMode ?: "local"}
    if(alert!=null)return RagAnswer(safetyAlert=alert,mode=mode)
    val points=r.optJSONArray("key_points")?.let{a->List(a.length()){a.optString(it)}.filter{it.isNotBlank()}}.orEmpty()
    val cits=r.optJSONArray("citations")?.let{a->
        List(a.length()){i->
            val o=a.getJSONObject(i)
            RagCitation(o.optLong("chunk_id"),o.optString("source"),o.optString("section"),
                o.optString("locator"),o.optString("excerpt"))
        }
    }.orEmpty()
    val fups=r.optJSONArray("followup_questions")?.let{a->List(a.length()){a.optString(it)}.filter{it.isNotBlank()}}.orEmpty()
    return RagAnswer(null,mode,r.optString("answer"),points,cits,fups,r.optString("workout_digest"))
}

suspend fun Config.syncWorkouts(training:Training):SyncResult {
    val payload=training.exportForSync()
    val (r,_)=call("/v1/workout/sync",payload,readTimeoutMs=15000)
    training.importDiaryJson(r.toString())
    return SyncResult(r.optInt("uploaded",0),r.optInt("total",0),r.optString("serverTime"))
}

internal data class Answer(val cues:List<String>,val compare:Boolean,val proofs:List<Proof>,
    val reason:String,val mode:String,val previous:JSONObject?=null,val question:String="",val stop:Boolean=false)

internal fun offline(e:Exercise,sex:String,id:Int?,why:String,tags:List<String> = emptyList()):Answer {
    val compare=id in e.roles.getValue(sex).compensation || "代偿酸胀" in tags
    val second=when {
        compare -> e.verified[1]
        "手臂先力竭" in tags -> e.verified[2]
        else -> e.verified[2]
    }
    val cues=if("目标肌没感觉" in tags && !compare && "手臂先力竭" !in tags)
        listOf(e.verified[0],e.verified[2],e.verified[1]).distinct()
    else listOf(e.verified[0],second).distinct()
    return Answer(cues,compare,e.proofs,
        "常见观察点 · "+e.verified[1]+"。仅凭感受无法判定代偿。",why+" · 离线速查")
}

internal suspend fun Config.request(t:Training,e:Exercise,sex:String,id:Int?,tags:List<String>,
                                    note:String,old:JSONObject?,feedback:String):Answer{
    val lines=t.diary.value.today.lifts.filter{it.fig==e.fig}.flatMap{it.sets}.filter{it.done}
    val body=JSONObject().put("exercise_name",e.zh).put("sex",sex)
        .put("selected_anatomy_nodes",JSONArray(listOfNotNull(id))).put("symptom_tags",JSONArray(tags))
        .put("user_note",note).put("training_context","今日已完成 "+lines.size+" 组  "+
            lines.takeLast(3).joinToString {it.kg+" kg × "+it.reps})
    if(old!=null)body.put("previous",old).put("feedback",feedback)
    val (r,mode)=call(if(old==null)"/v1/diagnose" else "/v1/followup",body,readTimeoutMs=18000)
    require(r.has("safety_alert"))
    if(!r.isNull("safety_alert"))return Answer(emptyList(),false,emptyList(),"","",stop=true)
    val steps=r.getJSONArray("quick_cues").run{List(length()){getString(it)}}
    require(steps.distinct().size in 2..3 && steps.all{it in e.verified})
    val refs=r.getJSONArray("citations").run{List(length()){i->
        val row=getJSONObject(i)
        require(row.getString("source")=="推拿按摩的解剖学基础 · 附录")
        e.proofs.single{ it.key==row.getString("section") && "印刷页 "+it.page==row.getString("locator") &&
            it.excerpt==row.getString("excerpt") }
    }}
    fun ids(name:String)=r.getJSONArray(name).run{List(length()){getJSONObject(it).getInt("id")}}
    val b=e.roles.getValue(sex)
    require(ids("target_muscles")==b.prime)
    val comps=ids("compensating_muscles")
    require(comps.isEmpty() || comps==b.compensation)
    require(refs.isNotEmpty() && (refs==e.proofs || refs==e.proofs.dropLast(1)))
    if(comps.isNotEmpty() || e.verified[1] in steps)require(refs==e.proofs)
    val label=when(mode){"model"->"AI 选取";"fallback"->"模型不可用 · 教材速查";else->"教材检索"}
    return Answer(steps,comps.isNotEmpty(),refs,r.getString("biomechanics_reason"),label,r,
        r.getJSONArray("followup_questions").optString(0))
}
