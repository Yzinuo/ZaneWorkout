package com.zane.workout.featurecoach

import android.content.Context
import com.zane.workout.coredatabase.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

class HttpStatusException(val code:Int, val serverMessage:String=""):Exception("HTTP $code")

data class ManualBenchmark(val fig:String, val weightKg:Double, val reps:Int)
data class PlanGenResult(val plan:AiPlan?=null, val safetyAlert:String?=null, val mode:String="model")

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
            c.connectTimeout=4500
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
            if(c.responseCode!=200){
                val errBody=runCatching{
                    c.errorStream?.bufferedReader()?.use{it.readText()}
                }.getOrNull().orEmpty()
                val msg=runCatching{JSONObject(errBody).optString("error")}.getOrDefault("")
                throw HttpStatusException(c.responseCode,msg)
            }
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
    // Older servers include a cumulative kg clause in this user-visible summary.
    val digest=r.optString("workout_digest").replace(Regex("""，总容量\s*[\d.]+\s*kg"""),"")
    return RagAnswer(null,mode,r.optString("answer"),points,cits,fups,digest)
}

suspend fun Config.syncWorkouts(training:Training):SyncResult {
    val payload=training.exportForSync()
    val (r,_)=call("/v1/workout/sync",payload,readTimeoutMs=15000)
    training.importDiaryJson(r.toString())
    return SyncResult(r.optInt("uploaded",0),r.optInt("total",0),r.optString("serverTime"))
}

suspend fun Config.generateAiPlan(
    t:Training,
    goal:String,
    category:String,
    weeks:Int,
    daysPerWeek:Int,
    enableWebSearch:Boolean,
    benchmarks:List<ManualBenchmark>
):PlanGenResult {
    val diary=t.diary.value
    val benchArr=JSONArray()
    benchmarks.forEach{b->
        if(b.weightKg>0.0 && b.reps>0){
            benchArr.put(JSONObject().put("fig",b.fig).put("weight_kg",b.weightKg).put("reps",b.reps))
        }
    }
    val body=JSONObject()
        .put("goal",goal.trim())
        .put("category",category)
        .put("weeks",weeks)
        .put("days_per_week",daysPerWeek)
        .put("enable_web_search",enableWebSearch)
        .put("history_stats",diary.historyStatsJson(t.exercises))
        .put("manual_benchmarks",benchArr)
        .put("rolling_7d_load",diary.rolling7dSummary(t.exercises))
        .put("local_digest",diary.localDigest28d(t.exercises))
    val (r,headerMode)=call("/v1/plans/generate",body,readTimeoutMs=45000)
    val alert=if(r.has("safety_alert") && !r.isNull("safety_alert")) r.optString("safety_alert").takeIf{it.isNotBlank()} else null
    val mode=r.optString("mode").ifBlank{headerMode ?: "model"}
    if(alert!=null) return PlanGenResult(plan=null,safetyAlert=alert,mode="safety")
    val days=r.optJSONArray("days")?.let{arr->
        List(arr.length()){di->
            val d=arr.getJSONObject(di)
            val items=d.optJSONArray("items")?.let{ia->
                List(ia.length()){ii->
                    val it=ia.getJSONObject(ii)
                    AiPlanItem(
                        fig=it.getString("fig"),
                        name=it.optString("name"),
                        equipment=it.optString("equipment"),
                        sets=it.optInt("sets",3),
                        reps=it.optString("reps","8-12"),
                        intensityPct=it.optDouble("intensity_pct",0.0),
                        rpe=it.optString("rpe","RPE 8"),
                        basis1RmKg=it.optDouble("basis_1rm_kg",0.0),
                        recommendedKg=it.optString("recommended_kg"),
                        weightNote=it.optString("weight_note"),
                        cue=it.optString("cue")
                    )
                }
            }.orEmpty()
            AiPlanDay(
                week=d.optInt("week",1),
                dayIndex=d.optInt("day_index",di),
                phase=d.optString("phase"),
                title=d.optString("title"),
                focus=d.optString("focus"),
                items=items
            )
        }
    }.orEmpty()
    val cits=r.optJSONArray("citations")?.let{arr->
        List(arr.length()){i->
            val c=arr.getJSONObject(i)
            AiPlanCitation(c.optString("source"),c.optString("section"),c.optString("locator"),c.optString("excerpt"))
        }
    }.orEmpty()
    val webs=r.optJSONArray("web_sources")?.let{arr->
        List(arr.length()){i->
            val w=arr.getJSONObject(i)
            AiPlanWebSource(w.optString("title"),w.optString("url"),w.optString("domain"),w.optString("snippet"))
        }
    }.orEmpty()
    val plan=AiPlan(
        id=java.util.UUID.randomUUID().toString(),
        name=r.optString("name").ifBlank{goal.trim().take(20)},
        goalTag=r.optString("goal_tag").ifBlank{category.ifBlank{"定制周期"}},
        weeks=r.optInt("weeks",1).coerceAtLeast(1),
        summary=r.optString("summary"),
        principle=r.optString("principle"),
        createdAt=diary.date,
        days=days,
        citations=cits,
        webSources=webs
    )
    return PlanGenResult(plan=plan,safetyAlert=null,mode=mode)
}

enum class PartRole(val api:String,val label:String) {
    COMPENSATING("compensating","发力/代偿"),
    DISCOMFORT("discomfort","紧绷/不适")
}

data class MarkedPart(val id:Int,val role:PartRole=PartRole.COMPENSATING) : java.io.Serializable

internal data class CoachCitation(val source:String,val section:String,val locator:String,val excerpt:String)
internal data class WebSource(val title:String,val url:String,val domain:String,val snippet:String)
internal data class Answer(
    val cues:List<String>,
    val compare:Boolean,
    val citations:List<CoachCitation>,
    val reason:String,
    val mode:String,
    val previous:JSONObject?=null,
    val question:String="",
    val safetyAlert:String?=null,
    val webSources:List<WebSource> = emptyList(),
    val webSearchUsed:Boolean=false,
    val compensatingIds:List<Int> = emptyList()
) {
    val stop get()=!safetyAlert.isNullOrBlank()
}

private fun Proof.toCoachCitation()=CoachCitation("《推拿按摩的解剖学基础》附录",key,"p.$page",excerpt)

internal fun offline(
    e:Exercise,
    sex:String,
    markedParts:List<MarkedPart>,
    nodes:Map<Int,Node>,
    why:String,
    tags:List<String> = emptyList(),
    note:String="",
    observation:Observation?=null,
    step:Fault?=null
):Answer {
    val rawText=(tags+note).joinToString(" ")
    val ids=markedParts.map{it.id}
    val names=ids.mapNotNull{nodes[it]?.zh}.distinct()
    if(redFlag(rawText)){
        val reason=if(names.isNotEmpty()){
            "在「${e.zh}」中，你标记的 ${names.joinToString("、")} 及周边肌腱、关节囊或滑囊在当前负荷与角度下可能受到过度牵拉或压迫。出现锐痛、刺痛、麻木、放射痛或弹响伴痛属于急性保护信号，请立即暂停负重与诱发动作；前往运动医学科或物理治疗师评估时，建议说明具体引发不适的动作阶段、关节角度及是否伴随放射或麻木感。"
        } else {
            "你在「${e.zh}」中反馈了急性疼痛、麻木或关节异常保护信号，可能涉及局部肌腱、关节囊、软骨或神经通路刺激。请立即暂停所有诱发不适的动作，不要带痛继续；就医评估时请记录疼痛出现的确切位置、动作角度以及是否在休息后缓解。"
        }
        return Answer(
            cues=emptyList(),
            compare=ids.isNotEmpty(),
            citations=e.evidenceFor(step).map(Proof::toCoachCitation),
            reason=reason,
            mode="安全保护 · 离线参考",
            safetyAlert=STOP,
            compensatingIds=ids
        )
    }
    val baseComp=e.roles.getValue(sex).compensation
    val compare=ids.isNotEmpty() || tags.any{it.contains("代偿")}
    val cues=when(observation){
        Observation.YES -> listOf(e.lesson.change,e.verified[0])
        Observation.NO -> listOf(e.verified[0],e.lesson.stable.substringAfterLast('。'))
        Observation.UNKNOWN -> listOf(e.verified[0],e.lesson.question)
        null -> listOf(e.verified[0],if(compare)e.verified[1] else e.verified[2])
    }
    val targeted=if(step==null)cues else listOf(step.cue,"复查 · "+step.check)
    val baseReason=step?.why ?: e.lesson.reason
    val reason=if(names.isNotEmpty()){
        "$baseReason 你在 3D 模型上标记了 ${names.joinToString("、")}，联网/云端恢复后可获得结合 9 本教材与联网解剖资料的深度归因，当前先按下方教材口令微调观察。"
    } else baseReason
    return Answer(
        cues=targeted,
        compare=compare,
        citations=e.evidenceFor(step).map(Proof::toCoachCitation),
        reason=reason,
        mode=if(why.isBlank())"本机教材速查" else "$why · 本机教材速查",
        compensatingIds=if(ids.isNotEmpty()) ids else if(compare) baseComp else emptyList()
    )
}

internal suspend fun Config.request(
    t:Training,
    e:Exercise,
    sex:String,
    markedParts:List<MarkedPart>,
    tags:List<String>,
    note:String,
    old:JSONObject?,
    feedback:String,
    enableWebSearch:Boolean=true,
    observation:Observation?=null,
    step:Fault?=null
):Answer {
    val diary=t.diary.value
    val lines=diary.today.lifts.filter{it.fig==e.fig}.flatMap{it.sets}.filter{it.done && !it.warmup}
    val prevSets=diary.last(e.fig).filter{it.done}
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
    val trainingCtx=buildString {
        append("今日已完成 ${lines.size} 正式组")
        if(lines.isNotEmpty()) append(" "+lines.takeLast(3).joinToString {it.kg+" kg × "+it.reps})
        append(overloadNote)
        if(step!=null) append(" · 关联偏差：${step.label}")
        else if(observation!=null) append(" · 自查「${e.lesson.question}」答「${observation.label}」")
    }.take(500)

    val symptoms=if(step==null)tags else (listOf("动作偏差·"+step.label)+tags).distinct().take(10)
    val markedArr=JSONArray().apply {
        markedParts.forEach { p->
            put(JSONObject().put("id",p.id).put("role",p.role.api))
        }
    }
    val body=JSONObject()
        .put("exercise_name",e.zh)
        .put("sex",sex)
        .put("selected_anatomy_nodes",JSONArray(markedParts.map{it.id}))
        .put("marked_parts",markedArr)
        .put("symptom_tags",JSONArray(symptoms))
        .put("user_note",note)
        .put("training_context",trainingCtx)
        .put("enable_web_search",enableWebSearch)
    if(old!=null)body.put("previous",old).put("feedback",feedback)

    val (r,mode)=call(if(old==null)"/v1/diagnose" else "/v1/followup",body,readTimeoutMs=28000)
    require(r.has("safety_alert"))

    val parsedRefs=r.optJSONArray("citations")?.run{
        List(length()){i->
            val row=getJSONObject(i)
            CoachCitation(
                row.optString("source"),
                row.optString("section"),
                row.optString("locator"),
                row.optString("excerpt")
            )
        }.filter{it.source.isNotBlank() && it.excerpt.isNotBlank()}
    }.orEmpty()
    val parsedWeb=r.optJSONArray("web_sources")?.run{
        List(length()){i->
            val row=getJSONObject(i)
            WebSource(
                row.optString("title"),
                row.optString("url"),
                row.optString("domain"),
                row.optString("snippet")
            )
        }.filter{it.title.isNotBlank() && it.url.isNotBlank()}
    }.orEmpty()
    val webUsed=r.optBoolean("web_search_used",parsedWeb.isNotEmpty())
    val compIds=r.optJSONArray("compensating_muscles")?.run{
        List(length()){i->getJSONObject(i).optInt("id",-1)}.filter{it>=0}
    }.orEmpty()
    val reason=r.optString("biomechanics_reason").trim()

    if(!r.isNull("safety_alert")){
        val alertText=r.optString("safety_alert").ifBlank{STOP}
        return Answer(
            cues=emptyList(),
            compare=compIds.isNotEmpty() || markedParts.isNotEmpty(),
            citations=parsedRefs,
            reason=reason,
            mode=if(webUsed)"安全警示 · 教材 + 联网" else "安全警示 · 解剖参考",
            previous=r,
            safetyAlert=alertText,
            webSources=parsedWeb,
            webSearchUsed=webUsed,
            compensatingIds=compIds.ifEmpty{markedParts.map{it.id}}
        )
    }

    val steps=r.getJSONArray("quick_cues").run{List(length()){getString(it).trim()}.filter{it.isNotEmpty()}}.take(4)
    require(steps.size>=2)
    val label=when(mode){
        "model" -> if(webUsed)"DeepSeek · 教材 + 联网" else "DeepSeek · 教材库"
        "fallback" -> "模型暂不可用 · 教材速查"
        else -> "教材检索"
    }
    val nextQ=r.optJSONArray("followup_questions")?.optString(0).orEmpty()
    val compare=compIds.isNotEmpty() || markedParts.isNotEmpty() || tags.any{it.contains("代偿")}
    return Answer(
        cues=steps,
        compare=compare,
        citations=parsedRefs.ifEmpty{e.evidenceFor(step).map(Proof::toCoachCitation)},
        reason=reason.ifBlank{e.lesson.reason},
        mode=label,
        previous=r,
        question=nextQ,
        safetyAlert=null,
        webSources=parsedWeb,
        webSearchUsed=webUsed,
        compensatingIds=compIds
    )
}
