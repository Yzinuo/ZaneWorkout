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
            if(prefs.contains("key"))prefs.edit().remove("key").apply()
            session?.let { return it }
            val savedUrl=prefs.getString("url",DEFAULT_CLOUD_URL)!!.ifBlank{DEFAULT_CLOUD_URL}
            val savedToken=prefs.getString("token",DEFAULT_SERVICE_TOKEN)!!
            val resolvedToken=if(savedToken.isBlank() && savedUrl==DEFAULT_CLOUD_URL) DEFAULT_SERVICE_TOKEN else savedToken
            return Config(
                savedUrl,
                prefs.getString("model","")!!,
                resolvedToken,
                ""
            )
        }
    }
    fun save(context:Context){
        validate()
        context.getSharedPreferences("coach",0).edit()
            .putString("url",base)
            .putString("model",model)
            .putString("token",token)
            .remove("key")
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
        require(key.isBlank() || local || u.scheme=="https")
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

suspend fun Config.askRag(question:String,exerciseName:String="",includeHistory:Boolean=true,localDigest:String=""):RagAnswer {
    val body=JSONObject()
        .put("question",question.trim())
        .put("exercise_name",exerciseName)
        .put("include_history",includeHistory)
        .put("limit",8)
    if(includeHistory && localDigest.isNotBlank()) body.put("local_digest",localDigest)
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

internal data class CoachCitation(val source:String,val section:String,val locator:String,val excerpt:String)
internal data class Answer(val cues:List<String>,val compare:Boolean,val citations:List<CoachCitation>,
    val reason:String,val mode:String,val previous:JSONObject?=null,val question:String="",val stop:Boolean=false)

private fun Proof.toCoachCitation()=CoachCitation("《推拿按摩的解剖学基础》附录",key,"p.$page",excerpt)

internal fun offline(e:Exercise,sex:String,id:Int?,why:String,tags:List<String> = emptyList(),
                     observation:Observation?=null,step:Fault?=null):Answer {
    val compare=id in e.roles.getValue(sex).compensation || ("代偿酸胀" in tags && observation==null)
    val cues=when(observation){
        Observation.YES -> listOf(e.lesson.change,e.verified[0])
        Observation.NO -> listOf(e.verified[0],e.lesson.stable.substringAfterLast('。'))
        Observation.UNKNOWN -> listOf(e.verified[0],e.lesson.question)
        null -> listOf(e.verified[0],if(compare)e.verified[1] else e.verified[2])
    }
    val targeted=if(step==null)cues else listOf(step.cue,"复查 · "+step.check)
    return Answer(targeted,compare,e.evidenceFor(step).map(Proof::toCoachCitation),
        step?.why ?: (e.lesson.reason+" 仅凭感受无法判定代偿。"),why+" · 离线速查")
}

internal suspend fun Config.request(t:Training,e:Exercise,sex:String,id:Int?,tags:List<String>,
                                    note:String,old:JSONObject?,feedback:String,observation:Observation?=null,
                                    step:Fault?=null):Answer{
    val diary=t.diary.value
    val lines=diary.today.lifts.filter{it.fig==e.fig}.flatMap{it.sets}.filter{it.done && !it.warmup}
    val prevSets=diary.last(e.fig)
    val prevBest=prevSets.maxByOrNull{it.grams}
    val todayBest=lines.maxByOrNull{it.grams}
    val overloadNote=if(prevBest!=null && todayBest!=null){
        val pKg=prevBest.kg.toBigDecimalOrNull()
        val tKg=todayBest.kg.toBigDecimalOrNull()
        val delta=if(pKg!=null && tKg!=null){
            val d=(tKg-pKg).stripTrailingZeros().toPlainString()
            if(tKg>pKg)"（较上次 +$d kg）" else if(tKg<pKg)"（较上次 $d kg）" else "（与上次同重）"
        } else ""
        " · 上次最佳 ${prevBest.kg} kg × ${prevBest.reps}$delta"
    } else ""
    val trainingCtx="今日已完成 "+lines.size+" 正式组 "+lines.takeLast(3).joinToString {it.kg+" kg × "+it.reps}+overloadNote
    val observationText=if(step!=null)"用户选择「${step.label}」。${step.why}建议先试「${step.cue}」"
        else "观察问题「${e.lesson.question}」回答「${observation?.label?:"未观察"}」"
    val teaching="新手练习 ${e.direction}。$observationText。${e.lesson.reason} 复查要看${step?.check ?: e.lesson.check} 请用日常语言解释一处偏差、调整和复查，勿凭酸胀判定代偿，勿把教学推论当成教材原话。"
    val symptoms=if(step==null)tags else listOf("动作偏差·"+step.label)+tags.take(9)
    val body=JSONObject().put("exercise_name",e.zh).put("sex",sex)
        .put("selected_anatomy_nodes",JSONArray(listOfNotNull(id))).put("symptom_tags",JSONArray(symptoms))
        .put("user_note",note).put("training_context","$trainingCtx · $teaching".take(500))
    if(old!=null)body.put("previous",old).put("feedback",feedback)
    val (r,mode)=call(if(old==null)"/v1/diagnose" else "/v1/followup",body,readTimeoutMs=18000)
    require(r.has("safety_alert"))
    if(!r.isNull("safety_alert"))return Answer(emptyList(),false,emptyList(),"","",stop=true)
    val steps=r.getJSONArray("quick_cues").run{List(length()){getString(it).trim()}.filter{it.isNotEmpty()}}.take(4)
    require(steps.size>=2)
    val parsedRefs=r.optJSONArray("citations")?.run{
        List(length()){i->
            val row=getJSONObject(i)
            CoachCitation(
                row.optString("source"),
                row.optString("section"),
                row.optString("locator"),
                row.optString("excerpt")
            )
        }.filter{citation->citation.source.isNotBlank() && (e.proofs+e.evidenceFor(step)).any{proof->
            proof.key==citation.section && proof.excerpt==citation.excerpt &&
                citation.locator.removePrefix("印刷页 ").removePrefix("p.").trim()==proof.page
        }}
    }.orEmpty()
    require(parsedRefs.isNotEmpty())
    r.optJSONObject("lesson_reference")?.let{ref->
        val local=e.lesson.reading
        require(ref.optString("source")==local.source && ref.optString("section")==local.section &&
            ref.optString("locator")==local.locator && ref.optString("excerpt")==local.anchor)
    }
    val compCount=r.optJSONArray("compensating_muscles")?.length() ?: 0
    val compare=compCount>0 || id in e.roles.getValue(sex).compensation || ("代偿酸胀" in tags && observation==null)
    var finalSteps=steps
    var finalRefs=parsedRefs
    var finalReason=r.optString("biomechanics_reason")
    var enriched=false
    var label=when(mode){"model"->"AI 选取口令 · 教材对照";"fallback"->"模型不可用 · 教材速查";else->"教材检索"}
    // Enrich with multi-book grounded RAG when LLM key is available & user supplied detail/followup
    if(key.isNotBlank() && !r.has("lesson_reference") && (note.isNotBlank() || old!=null || observation!=null || step!=null)){
        val qText=buildString {
            append("${e.zh} 动作纠偏：")
            append(teaching)
            if(tags.isNotEmpty()) append(tags.joinToString("、"))
            if(note.isNotBlank()) append("；$note")
            if(old!=null && feedback.isNotBlank()) append("；试后反馈：$feedback")
            if(overloadNote.isNotBlank()) append(overloadNote)
        }
        val rag=try{askRag(qText,e.zh,true,diary.localDigest28d(t.exercises))}
            catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
            catch(_:Exception){null}
        if(rag?.safetyAlert!=null) return Answer(emptyList(),false,emptyList(),"","",stop=true)
        if(rag!=null && rag.mode=="model" && rag.keyPoints.size>=2 && rag.citations.any{
                it.source.isNotBlank() && it.locator.isNotBlank() && it.excerpt.isNotBlank()
            }){
            enriched=true
            finalSteps=rag.keyPoints.take(3)
            if(rag.answer.isNotBlank()) finalReason=rag.answer
            val extra=rag.citations.filter{it.source.isNotBlank() && it.locator.isNotBlank() && it.excerpt.isNotBlank()}
                .map{CoachCitation(it.source,it.section,it.locator,it.excerpt)}
            if(extra.isNotEmpty()) finalRefs=(extra+parsedRefs).distinctBy{it.source+it.locator+it.excerpt.take(24)}.take(6)
            label="DeepSeek · 多书 RAG"
        }
    }
    if(observation!=null && old==null && !enriched){
        val guided=offline(e,sex,id,"",tags,observation).cues
        finalSteps=if(mode=="model")(listOf(guided[if(observation==Observation.YES)0 else 1])+steps).distinct() else guided
        if(mode!="model")label="动作自查 · 教材对照"
    }
    if(step!=null && old==null){
        val tailored=listOf(step.cue,"复查 · "+step.check)
        finalSteps=if(mode=="model" || enriched)(tailored+finalSteps).distinct() else tailored
        if(mode!="model" && !enriched)finalReason=step.why
    }
    if(step!=null){
        val related=e.evidenceFor(step).map(Proof::toCoachCitation)
        finalRefs=(related+finalRefs.filterNot{it in parsedRefs}).distinctBy{it.source+it.locator+it.excerpt}
    }
    val reason=step?.why ?: e.lesson.reason
    if(!finalReason.startsWith(reason))finalReason=reason+" "+finalReason
    return Answer(finalSteps.take(3),compare,finalRefs,finalReason,label,r,
        r.optJSONArray("followup_questions")?.optString(0).orEmpty())
}
