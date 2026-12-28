package com.zane.workout.coredatabase

import android.content.Context

data class Cue(val label:String, val change:String, val check:String, val aliases:List<String> = emptyList(),
               val compare:Boolean=false)

// Keep existing search aliases and append the individual teaching cases.
val Exercise.guides:List<Cue> get(){
    fun cue(label:String,compare:Boolean=false,aliases:List<String> = emptyList(),reverse:Boolean=false)=
        Cue(label,verified[if(reverse)2 else 0],verified[if(compare)1 else if(reverse)0 else 2],aliases,compare)
    val defaults=when(zh){
        "高位下拉" -> listOf(cue("背没感觉",aliases=listOf("背无感","背没感","目标肌没感觉")),
            cue("手臂先累",aliases=listOf("手臂先力竭","二头先累"),reverse=true),cue("耸肩",true))
        "杠铃卧推" -> listOf(cue("胸没感觉",aliases=listOf("胸无感","目标肌没感觉")),
            cue("推不稳",reverse=true),cue("耸肩",true))
        "罗马尼亚硬拉" -> listOf(cue("腿后没感觉",aliases=listOf("腿后侧没感觉","目标肌没感觉")),
            cue("杠离腿远",reverse=true),cue("顶端后仰",true),cue("腰先累",aliases=listOf("下背先累")))
        else -> listOf(cue(lesson.faults.first().label,true,aliases=listOf("常见错误")))
    }
    return defaults+lesson.faults.filter { f->defaults.none { it.label==f.label } }.map { cue(it.label) }
}
val Exercise.reminder:String get()=verified.first()
private val synonyms=mapOf(
    "胸肌" to "胸大肌","大腿后侧" to "腘绳肌","腿后侧" to "腘绳肌","腿后" to "腘绳肌",
    "大腿前侧" to "股四头肌","腿前侧" to "股四头肌","股四头" to "股四头肌",
    "背部" to "背","胸部" to "胸","臀部" to "臀","肩部" to "肩","腹肌" to "腹直肌",
    "二头" to "肱二头肌","二头肌" to "肱二头肌","三头" to "肱三头肌","三头肌" to "肱三头肌",
    "前三角" to "三角肌前束","后束" to "三角肌后束","中束" to "三角肌中束","前束" to "三角肌前束",
    "龙门架" to "绳索","上胸" to "上斜哑铃卧推","背阔" to "背阔肌")
private val actionAliases=mapOf(
    "杠铃卧推" to listOf("平板卧推","平板杠铃卧推","卧推杠铃"),
    "哑铃卧推" to listOf("平板哑铃卧推"),
    "罗马尼亚硬拉" to listOf("rdl","罗马硬拉","罗马尼亚式硬拉"),
    "高位下拉" to listOf("高拉","下拉机","高位拉背"),
    "杠铃弯举" to listOf("二头弯举","杠铃二头弯举"),
    "俯卧撑" to listOf("伏地挺身","pushup"),
    "倒蹬腿举" to listOf("腿推","倒蹬机"))
private val muscleGroups=listOf(
    Regex("斜方肌降部") to "上斜方肌",Regex("斜方肌横部") to "中斜方肌",Regex("斜方肌升部") to "下斜方肌",
    Regex("三角肌锁骨部") to "三角肌前束",Regex("三角肌肩峰部") to "三角肌中束",Regex("三角肌肩胛冈部") to "三角肌后束",
    Regex("股直肌|股内侧肌|股外侧肌|股中间肌") to "股四头肌",
    Regex("半腱肌|半膜肌|股二头肌") to "腘绳肌",
    Regex("胸最长肌|腰髂肋肌|胸棘肌") to "竖脊肌", Regex("菱形肌") to "菱形肌",
    Regex("肱二头肌") to "肱二头肌",Regex("肱三头肌") to "肱三头肌",Regex("腓肠肌") to "腓肠肌")
private fun group(zh:String)=muscleGroups.firstOrNull { it.first.containsMatchIn(zh) }?.second ?: zh
private fun names(zh:String):List<String> = buildList {
    add(zh);add(group(zh))
    if(zh in listOf("冈上肌","冈下肌","小圆肌","肩胛下肌"))add("肩袖")
}
fun Map<Int,Node>.summary(ids:List<Int>):String = ids.map { group(getValue(it).zh) }.distinct()
    .map { if(it=="腘绳肌")"大腿后侧" else it }.sortedBy { if(it=="臀大肌")0 else 1 }.joinToString(" · ")

val Exercise.equipment:String get()=when {
    zh in listOf("俯卧撑","仰卧卷腹","臀桥","保加利亚分腿蹲","站姿提踵")->"自重"
    zh=="引体向上"->"单杠"
    zh.contains("杠铃") || zh=="罗马尼亚硬拉"->"杠铃"
    zh.contains("哑铃")||zh in listOf("锤式弯举","过顶臂屈伸","反向飞鸟","高脚杯深蹲")->"哑铃"
    zh.contains("绳索")||zh in listOf("高位下拉","坐姿划船","直臂下压")->"绳索"
    else->"固定器械"
}

enum class Match(val label:String) {
    EXACT(""), NAME(""), ISSUE("动作纠错"), PRIME("主练"), ASSIST("协同"), STABLE("稳定"), RISK("可能代偿")
}
data class Hit(val exercise:Exercise,val kind:Match,val cue:Int?=null)
private data class SearchRecord(val exercise:Exercise,val names:List<String>,val roleTerms:List<String>)
class AtlasIndex(catalog:Catalog) {
    private val records=catalog.exercises.map { e->
        val b=e.roles.getValue("Male")
        val roles=listOf(b.prime,b.synergist,b.stabilizer,b.compensation).map { ids->
            ids.flatMap { id->catalog.nodes.getValue("Male").getValue(id).let {names(it.zh)+it.en} }.joinToString(" ").lowercase()
        }
        SearchRecord(e,listOf(e.zh,e.en.lowercase(),e.fig.lowercase())+actionAliases[e.zh].orEmpty(),roles)
    }
    private val issues=records.flatMap { r->r.exercise.guides.flatMap { listOf(it.label)+it.aliases } }
        .distinct().sortedByDescending { it.length }
    private fun splitIssue(word:String):List<String>{
        val suffix=issues.firstOrNull { word.length>it.length && word.endsWith(it) }
            ?: return listOf(word)
        return listOf(word.dropLast(suffix.length),suffix)
    }
    fun search(input:String):List<Hit> {
        val query=input.trim().lowercase()
        val tokens=query.split(Regex("\\s+")).filter { it.isNotEmpty() }.flatMap(::splitIssue).map { word->
            val key=word.removePrefix("练").ifEmpty { word }
            synonyms[key] ?: key
        }
        return records.mapNotNull { record->
            val e=record.exercise
            if(tokens.isEmpty())return@mapNotNull Hit(e,Match.NAME)
            if(query in record.names)return@mapNotNull Hit(e,Match.EXACT)
            var kind=Match.NAME
            var cue:Int?=null
            for(word in tokens) {
                if(word in listOf("胸","背","肩","腿","臀","手臂","核心")) {
                    if(e.region!=word)return@mapNotNull null
                    continue
                }
                if(record.names.any { it.contains(word) } || e.equipment.contains(word) ||
                    e.joint.contains(word)||e.direction.contains(word))continue
                val issue=e.guides.indexOfFirst { it.label==word || word in it.aliases }
                if(issue>=0 || e.error.substringBefore("，").contains(word)){
                    cue=if(issue>=0)issue else e.guides.indexOfFirst { it.compare }
                    kind=maxOf(kind,Match.ISSUE)
                    continue
                }
                val role=record.roleTerms.indexOfFirst { it.contains(word) }
                if(role<0)return@mapNotNull null
                kind=maxOf(kind,listOf(Match.PRIME,Match.ASSIST,Match.STABLE,Match.RISK)[role])
            }
            Hit(e,kind,cue)
        }.sortedBy { it.kind }
    }
}

fun redFlag(input:String):Boolean {
    val text=input.lowercase().filter { it.isLetter() }
    val acute=listOf("锐痛","刺痛","刺疼","剧痛","关节痛","弹响伴痛","麻木","发麻","麻了","酥麻","麻痹","针刺","放射","拉伤","受伤","扭伤","肿胀","numb","tingl","脱臼","撕裂","胸闷","头晕","呼吸困难","sharp","radiat","injury","sprain","strain")
    if(acute.any(text::contains))return true
    val residual=text
        .replace(Regex("(没|没有|不|无|不算|并非|不是)(什么)?(酸|胀)?[痛疼](感)?"),"")
        .replace(Regex("酸[痛疼]"),"")
    return listOf("痛","疼","pain","hurts").any(residual::contains)
}
const val STOP="请立即停练，不要带痛继续。请咨询运动医学医生或物理治疗师。"

// The stage-one notebook stays local. Stable figure keys survive a title change.
class Notebook(context:Context) {
    private val prefs=context.getSharedPreferences("atlas.notebook",Context.MODE_PRIVATE)
    var sex:String
        get()=prefs.getString("sex","Male")!!
        set(value){ prefs.edit().putString("sex",value).apply() }
    var theme:String
        get()=prefs.getString("theme","paper")!!
        set(value){ prefs.edit().putString("theme",value).apply() }
    var activePlan:String
        get()=prefs.getString("active_plan","")!!
        set(value){ prefs.edit().putString("active_plan",value).apply() }
    var hinted:Boolean
        get()=prefs.getBoolean("hint",false)
        set(value){prefs.edit().putBoolean("hint",value).apply()}
    var favorites:Set<String>
        get()=prefs.getStringSet("favorites",emptySet()).orEmpty().toSet()
        set(value){prefs.edit().putStringSet("favorites",value).apply()}
    fun recent()=prefs.getString("recent","").orEmpty().split(',').filter { it.isNotEmpty() }
    fun setRecent(list:List<String>){
        prefs.edit().putString("recent",list.distinct().take(3).joinToString(",")).apply()
    }
    fun visit(fig:String):List<String> {
        val updated=(listOf(fig)+recent()).distinct().take(3)
        prefs.edit().putString("recent",updated.joinToString(",")).apply()
        return updated
    }
    fun note(fig:String)=prefs.getString("note.$fig","").orEmpty()
    fun clearNote(fig:String){ prefs.edit().putString("note.$fig","").apply() }
    fun save(fig:String,value:String){
        val cleaned=value.trim()
        if(cleaned.isNotEmpty())require(!redFlag(cleaned))
        prefs.edit().putString("note.$fig",cleaned).apply()
    }
    fun customExercises():List<AnalyzedExercise> =
        AnalyzedExerciseCodec.decodeList(prefs.getString("custom_exercises","").orEmpty())
    fun saveCustomExercise(item:AnalyzedExercise):List<AnalyzedExercise> {
        val next=(listOf(item)+customExercises().filterNot{it.id==item.id || it.name.equals(item.name,ignoreCase=true)}).take(30)
        prefs.edit().putString("custom_exercises",AnalyzedExerciseCodec.encodeList(next)).apply()
        return next
    }
    fun removeCustomExercise(id:String):List<AnalyzedExercise> {
        val next=customExercises().filterNot{it.id==id}
        prefs.edit().putString("custom_exercises",AnalyzedExerciseCodec.encodeList(next)).apply()
        return next
    }
}
