package com.zane.workout.coredatabase

import android.content.Context
import androidx.room.Room
import com.zane.workout.coredatabase.TrainingDb.*
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.objects()=List(length()){getJSONObject(it)}
private fun JSONArray.numbers()=List(length()){getInt(it)}
data class SetLine(val kg:String="",val reps:String="",val done:Boolean=false,val warmup:Boolean=false) : java.io.Serializable {
    val valid get()=kg.toBigDecimalOrNull()?.signum()?.let{it>=0}==true && (reps.toIntOrNull()?:0)>0
    val grams get()=if(done && valid && !warmup) kg.toBigDecimal().movePointRight(3).toLong()*reps.toLong() else 0L
    fun performance()=if(kg.toBigDecimalOrNull()?.signum()==0)"自重 × $reps" else "$kg kg × $reps"
    fun toggle(reference:SetLine):SetLine {
        if(done)return copy(done=false)
        val filled=SetLine(kg.ifEmpty{reference.kg},reps.ifEmpty{reference.reps},true,warmup)
        return if(filled.valid)filled.copy(kg=filled.kg.toBigDecimal().stripTrailingZeros().toPlainString(),
            reps=filled.reps.toInt().toString()) else this
    }
}
fun kgText(grams:Long)=grams.toBigDecimal().movePointLeft(3).stripTrailingZeros().toPlainString()
fun estimateEpley1Rm(weightKg:Double, reps:Int):Double =
    if(weightKg<=0.0 || reps<=0) 0.0 else if(reps<=1) weightKg else weightKg*(1.0+reps/30.0)

data class Lift(val fig:String,val goal:String="8-12",val sets:List<SetLine> = List(3){SetLine()},
                val id:String=UUID.randomUUID().toString(),
                val targetKg:String="",
                val targetNote:String=""):java.io.Serializable{
    val completed get()=sets.count { it.done && !it.warmup }
    val workingTotal get()=sets.count { !it.warmup }
    val allDone get()=workingTotal>0 && completed==workingTotal
    val written get()=sets.any{it.kg.isNotEmpty() || it.reps.isNotEmpty()}
    fun trimEmptyTail():Lift {
        if(completed==0)return this
        return copy(sets=sets.dropLastWhile{it==SetLine()})
    }
    fun insertWarmup():Lift {
        val at=sets.indexOfFirst{!it.warmup}.let{if(it<0)sets.size else it}
        return copy(sets=sets.toMutableList().apply{add(at,SetLine(warmup=true))})
    }
    fun fewerSets():Lift {
        val blank=sets.indexOfLast{it==SetLine()}
        return if(workingTotal<=1 || blank<0)this else copy(sets=sets.filterIndexed{i,_->i!=blank})
    }
    fun replaceWith(newFig:String)=copy(fig=newFig,sets=sets.map{SetLine(warmup=it.warmup)},targetKg="",targetNote="")
}
data class Session(val date:String,val template:String="",val ordinal:Int=0,val title:String="自由训练",
                   val lifts:List<Lift> = emptyList(),val doneStretches:Set<String> = emptySet(),
                   val ended:Boolean=false):java.io.Serializable{
    val free get()=template.isBlank() && title=="自由训练" && lifts.none{it.targetNote.isNotBlank() || it.targetKg.isNotBlank()}
    val finished get()=if(free) ended && count>0 else count>0 && lifts.all{it.allDone}
    val activeExercises get()=lifts.count{it.completed>0}
    fun append(lift:Lift)=copy(lifts=lifts+lift,ended=false)
    fun finishFree():Session {
        if(!free || count==0)return this
        return copy(ended=true,lifts=lifts.map{it.trimEmptyTail()})
    }
    val volume get()=lifts.sumOf { it.sets.sumOf(SetLine::grams) }
    val count get()=lifts.sumOf(Lift::completed)
    fun change(next:Lift)=copy(lifts=lifts.map {if(it.id==next.id)next else it})
    fun move(id:String,delta:Int):Session{
        val i=lifts.indexOfFirst{it.id==id}
        if(i<0 || i+delta !in lifts.indices)return this
        return copy(lifts=lifts.toMutableList().apply{add(i+delta,removeAt(i))})
    }
}
data class Prescription(val fig:String,val sets:Int,val reps:String,val source:String)
data class PlanDay(val title:String,val items:List<Prescription>)
data class Plan(val code:String,val name:String,val source:String,val days:List<PlanDay>){
    fun applyTo(date:String,index:Int):Session {
        val d=days[index]
        return Session(date,code,index,d.title,d.items.map{Lift(it.fig,it.reps,List(it.sets){SetLine()})})
    }
}
data class Stretch(val id:String,val title:String,val group:String,val seconds:Int,val rounds:Int,
                   val cue:String,val warning:String,val source:String,val jointPage:String,val action:String,
                   val targets:Map<String,List<Int>>){
    val dose get()="${seconds}s × $rounds"
}
data class Diary(val date:String,val days:Map<String,Session>,val notes:Map<String,String>,val failed:Boolean=false,
                 val customDays:Map<Pair<String,Int>,PlanDay> = emptyMap()){
    val today get()=days[date]?:Session(date)
    val history:List<Session> by lazy { days.values.sortedByDescending{it.date} }
    private val lastByFig:Map<String,List<SetLine>> by lazy {
        val result=HashMap<String,List<SetLine>>()
        for(session in history){
            if(session.date>=date)continue
            for(lift in session.lifts.asReversed()){
                if(lift.fig !in result && lift.completed>0){
                    // Keep holes so a skipped set never shifts a later comparison.
                    result[lift.fig]=lift.sets.filterNot{it.warmup}.dropLastWhile{!it.done}
                        .map{if(it.done)it else SetLine()}
                }
            }
        }
        result
    }
    fun last(fig:String)=lastByFig[fig].orEmpty()
    fun next(plan:Plan):Int {
        val last=history.firstOrNull{it.date<=date && it.template==plan.code}?:return 0
        return (last.ordinal+if(last.count>0)1 else 0)%plan.days.size
    }
    fun export(book:Notebook):String {
        val entries=JSONArray()
        for(day in history){
            val items=JSONArray()
            for(lift in day.lifts){
                val sets=JSONArray()
                for(s in lift.sets)sets.put(JSONObject().put("kg",s.kg).put("reps",s.reps).put("done",s.done).put("warmup",s.warmup))
                items.put(JSONObject().put("fig",lift.fig).put("id",lift.id).put("goal",lift.goal)
                    .put("targetKg",lift.targetKg).put("targetNote",lift.targetNote).put("sets",sets))
            }
            entries.put(JSONObject().put("date",day.date).put("template",day.template).put("dayIndex",day.ordinal)
                .put("title",day.title).put("volumeKg",kgText(day.volume)).put("items",items)
                .put("ended",day.ended).put("doneStretches",JSONArray(day.doneStretches.sorted())))
        }
        return JSONObject().put("version",1).put("sessions",entries).put("notes",JSONObject(notes))
            .put("customDays",JSONArray(customDays.map{(key,day)->day.toCustomJson(key.first,key.second)}))
            .put("model",book.sex).put("favorites",JSONArray(book.favorites)).put("recent",JSONArray(book.recent())).toString(2)
    }
}

// Separate day keys keep the bundled template and source references intact across app updates.
private const val CUSTOM="personal/"
private fun PlanDay.toCustomJson(code:String,index:Int)=JSONObject().put("code",code).put("index",index)
    .put("items",JSONArray(items.map{JSONObject().put("fig",it.fig).put("sets",it.sets).put("reps",it.reps)}))
fun validGoal(value:String):Boolean{
    if(!value.matches(Regex("[1-9][0-9]{0,2}(-[1-9][0-9]{0,2})?")))return false
    return value.substringBefore('-').toInt()<=value.substringAfter('-').toInt()
}

class Training private constructor(private val context:Context,val db:TrainingDb,val catalog:Catalog){
    companion object {
        @Volatile private var instance:Training?=null
        fun open(context:Context):Training=instance ?: synchronized(this) {
            instance ?: create(context,Room.databaseBuilder(context.applicationContext,TrainingDb::class.java,"training.db")
                .addMigrations(TrainingDb.MIGRATION_1_2,TrainingDb.MIGRATION_2_3,TrainingDb.MIGRATION_3_4,TrainingDb.MIGRATION_4_5).build())
                .also {instance=it}
        }
        fun create(context:Context,db:TrainingDb)=Training(context.applicationContext,db,loadCatalog(context.assets))
    }
    val book=Notebook(context)
    private val dao=db.store()
    private val writer=Executors.newSingleThreadExecutor()
    val exercises=catalog.exercises.associateBy{it.fig}
    private fun read(name:String)=context.assets.open("$name.json").bufferedReader().use{it.readText()}
    private data class StretchLink(val id:String,val hasPrime:Boolean)
    private val stretchLinks:Map<String,Map<String,List<StretchLink>>> = run {
        val root=JSONObject(read("stretch_links"))
        buildMap {
            root.keys().forEach { fig->
                val bySex=root.getJSONObject(fig)
                put(fig,buildMap {
                    bySex.keys().forEach { sex->
                        val arr=bySex.getJSONArray(sex)
                        put(sex,List(arr.length()){i->
                            val o=arr.getJSONObject(i)
                            StretchLink(o.getString("id"),o.getJSONArray("prime").length()>0)
                        })
                    }
                })
            }
        }
    }
    private fun noteRow(key:String,value:String)=ExercisePersonalNote().apply {fig=key;cue=value}
    private fun seed(){
        db.runInTransaction {
            val templates=JSONArray(read("workout_templates")).objects()
            val stored=dao.exercises().associateBy{it.fig}
            JSONArray(read("exercises_v1")).objects().forEach { o->
                val key=o.getString("fig")
                if(stored[key]?.json!=o.toString())dao.exercise(ExerciseRecord().apply{fig=key;json=o.toString()})
            }
            val bundledStretches=JSONArray(read("stretches_v1")).objects()
            val existingStretches=dao.stretches().associateBy{it.id}
            val expectedIds=bundledStretches.map{it.getString("id")}.toSet()
            if(existingStretches.keys!=expectedIds || bundledStretches.any{existingStretches[it.getString("id")]?.json!=it.toString()}){
                dao.clearStretches()
                bundledStretches.forEach { o->
                    dao.stretch(StretchRecord().apply{id=o.getString("id");json=o.toString()})
                }
            }
            // Refresh edited plans with the APK, retaining every saved session.
            val known=dao.days().associateBy{it.code to it.ordinal}
            templates.forEach { o->
                    val key=o.getString("code")
                    dao.template(WorkoutTemplate().apply{code=key;name=o.getString("name");source=o.getString("source")})
                    o.getJSONArray("days").objects().forEachIndexed { i,d->
                        if(known[key to i]?.json!=d.toString())
                            dao.day(WorkoutTemplateDay().apply{code=key;ordinal=i;json=d.toString()})
                    }
            }
            // Migrate legacy v0.2 SharedPreferences notes only when Room has no note yet.
            val existingNotes=dao.notes().associate{it.fig to it.cue}
            for(fig in exercises.keys){
                val legacy=book.note(fig)
                if(existingNotes[fig].isNullOrBlank() && legacy.isNotBlank())dao.note(noteRow(fig,legacy))
            }
        }
    }
    init {seed()}
    val originalPlans=dao.days().groupBy{it.code}.let { groups->
        dao.templates().map { t->
            Plan(t.code,t.name,t.source,groups.getValue(t.code).map { day->
                val o=JSONObject(day.json)
                PlanDay(o.getString("title"),o.getJSONArray("items").objects().map {
                    Prescription(it.getString("fig"),it.getInt("sets"),it.getString("reps"),
                        "表"+it.getInt("sheet")+" · 第"+it.getInt("row")+"行  "+it.getString("original")+"\n"+it.getString("groupSets").replace("\n"," "))})
            })
        }
    }
    @Volatile private var cachedCustomKey:Map<Pair<String,Int>,PlanDay>?=null
    @Volatile private var cachedPlans:List<Plan> = originalPlans
    val plans:List<Plan> get() {
        val custom=diary.value.customDays
        if(custom===cachedCustomKey)return cachedPlans
        val next=if(custom.isEmpty()) originalPlans else originalPlans.map{p->
            p.copy(days=p.days.mapIndexed{i,day->custom[p.code to i] ?: day})
        }
        cachedPlans=next
        cachedCustomKey=custom
        return next
    }
    private fun customDay(code:String,index:Int,items:List<Prescription>):PlanDay{
        val original=originalPlans.first{it.code==code}.days[index]
        require(items.isNotEmpty() && items.all{it.fig in exercises && it.sets in 1..100 && validGoal(it.reps)})
        return PlanDay(original.title,items)
    }
    private fun parseDay(o:JSONObject):Pair<Pair<String,Int>,PlanDay>{
        val code=o.getString("code")
        val index=o.getInt("index")
        return (code to index) to customDay(code,index,o.getJSONArray("items").objects().map{
            Prescription(it.getString("fig"),it.getInt("sets"),it.getString("reps"),"个人调整")
        })
    }
    @Synchronized private fun setDay(code:String,index:Int,day:PlanDay?){
        val old=state.value
        val key=code to index
        state.value=old.copy(customDays=if(day==null)old.customDays-key else old.customDays+(key to day))
        queue{
            if(day==null)dao.deleteDay(CUSTOM+code,index)
            else dao.day(WorkoutTemplateDay().also{
                it.code=CUSTOM+code;it.ordinal=index;it.json=day.toCustomJson(code,index).toString()
            })
        }
    }
    fun savePlanDay(draft:Session){
        val items=draft.lifts.map{Prescription(it.fig,it.workingTotal,it.goal,"个人调整")}
        setDay(draft.template,draft.ordinal,customDay(draft.template,draft.ordinal,items))
    }
    fun resetPlanDay(code:String,index:Int)=setDay(code,index,null)
    val stretches=dao.stretches().map { row->
        val o=JSONObject(row.json)
        fun s(k:String)=o.getString(k)
        Stretch(row.id,s("title"),s("group"),o.getInt("seconds"),o.getInt("rounds"),s("cue"),s("warning"),
            s("source"),s("jointPage"),s("action"),catalog.nodes.keys.associateWith{o.getJSONObject("targets").getJSONArray(it).numbers()})
    }
    private fun restore():Diary{
        val logs=dao.logs().groupBy{it.itemId}
        val items=dao.items().groupBy{it.date}
        val sessions=dao.sessions().associate{ d->d.date to Session(d.date,d.template,d.ordinal,d.title,
            items[d.date].orEmpty().map { i->Lift(i.fig,i.goal,logs.getValue(i.id).map{SetLine(it.weight,it.reps,it.done,it.warmup)},i.id,i.targetKg,i.targetNote) },
            d.doneStretches.split(',').filter{it.isNotEmpty()}.toSet(),d.ended)}
        val custom=dao.days().filter{it.code.startsWith(CUSTOM)}.mapNotNull{
            runCatching{parseDay(JSONObject(it.json))}.getOrNull()
        }.toMap()
        return Diary(LocalDate.now().toString(),sessions,dao.notes().filter{it.cue.isNotBlank()}.associate{it.fig to it.cue},
            customDays=custom)
    }
    private val state=MutableStateFlow(restore())
    val diary=state.asStateFlow()
    @Synchronized fun refreshDate(day:String=LocalDate.now().toString()){
        state.value=state.value.copy(date=day)
    }
    @Synchronized private fun failed(){state.value=state.value.copy(failed=true)}
    private fun queue(task:()->Unit)=writer.execute {
        try{ task() }catch(e:Exception){android.util.Log.e("Training","Save failed",e);failed()}
    }
    @Synchronized fun edit(day:Session){
        require(day.lifts.all { it.fig in exercises && it.sets.isNotEmpty() && it.sets.all { s->!s.done || s.valid } })
        val old=state.value
        state.value=old.copy(days=old.days+(day.date to day))
        queue{persist(day)}
    }
    @Synchronized fun note(fig:String,text:String){
        val cleaned=text.trim()
        val d=state.value
        state.value=d.copy(notes=if(cleaned.isBlank())d.notes-fig else d.notes+(fig to cleaned))
        if(cleaned.isBlank())book.clearNote(fig) else if(!redFlag(cleaned))book.save(fig,cleaned)
        queue{dao.note(noteRow(fig,cleaned))}
    }
    @Synchronized fun toggleStretch(date:String,stretchId:String){
        val old=state.value
        val cur=old.days[date] ?: Session(date)
        val nextDone=if(stretchId in cur.doneStretches)cur.doneStretches-stretchId else cur.doneStretches+stretchId
        val next=cur.copy(doneStretches=nextDone)
        state.value=old.copy(days=old.days+(date to next))
        queue{persist(next)}
    }
    @Synchronized fun deleteSession(date:String){
        val old=state.value
        state.value=old.copy(days=old.days-date)
        queue{dao.deleteSession(date)}
    }
    @Synchronized fun reuseSessionToToday(sourceDate:String):Boolean{
        val old=state.value
        val src=old.days[sourceDate] ?: return false
        if(src.lifts.isEmpty())return false
        val cloned=src.lifts.map{l->
            Lift(l.fig,l.goal,l.sets.map{SetLine(warmup=it.warmup)})
        }
        val next=Session(old.date,src.template,src.ordinal,src.title,cloned)
        edit(next)
        return true
    }
    private val aiPlansFile = File(context.filesDir, "ai_plans_v1.json")
    private val aiPlansState = MutableStateFlow(loadAiPlans())
    val aiPlans = aiPlansState.asStateFlow()

    private fun loadAiPlans():List<AiPlan> = runCatching {
        if(!aiPlansFile.exists()) return emptyList()
        val arr=JSONArray(aiPlansFile.readText(Charsets.UTF_8))
        arr.objects().mapNotNull(::parseAiPlan)
    }.getOrDefault(emptyList())

    private fun writeAiPlans(list:List<AiPlan>){
        val arr=JSONArray(list.map(::aiPlanToJson))
        queue {
            runCatching { aiPlansFile.writeText(arr.toString(), Charsets.UTF_8) }
        }
    }

    @Synchronized fun saveAiPlan(plan:AiPlan){
        val next=listOf(plan) + aiPlansState.value.filterNot{it.id==plan.id}
        aiPlansState.value=next
        writeAiPlans(next)
    }

    @Synchronized fun deleteAiPlan(id:String){
        val next=aiPlansState.value.filterNot{it.id==id}
        aiPlansState.value=next
        writeAiPlans(next)
    }

    fun awaitWrites(){writer.submit{}.get()}
    fun closeForTest(){awaitWrites();writer.shutdown();db.close()}
    private fun persist(day:Session){
        db.runInTransaction {
            // REPLACE cascades to this date's old items. No other date is touched.
            dao.session(WorkoutSession().apply{
                date=day.date;title=day.title;template=day.template;ordinal=day.ordinal;volumeGrams=day.volume
                ended=day.ended
                doneStretches=day.doneStretches.sorted().joinToString(",")
            })
            day.lifts.forEachIndexed { index,lift->
                dao.item(WorkoutExerciseItem().apply{
                    id=lift.id;date=day.date;fig=lift.fig;position=index;goal=lift.goal
                    targetKg=lift.targetKg;targetNote=lift.targetNote
                })
                dao.sets(lift.sets.mapIndexed { i,s->WorkoutSetLog().apply{
                    itemId=lift.id;position=i;weight=s.kg;reps=s.reps;done=s.done;warmup=s.warmup
                }})
            }
        }
    }
    fun recommend(day:Session,sex:String):List<Stretch>{
        val active=day.lifts.filter{it.completed>0}.ifEmpty {day.lifts}
        val ranks=HashMap<String,Int>()
        for(lift in active) for(link in stretchLinks[lift.fig]?.get(sex).orEmpty()){
            val score=if(link.hasPrime)100 else 10
            ranks[link.id]=(ranks[link.id]?:0)+score*maxOf(1,lift.completed)
        }
        // Prefer supported variants. Show one card per region, with alternatives in detail.
        return stretches.filter{it.id in ranks}.sortedByDescending{ranks.getValue(it.id)}
            .filterNot{it.id=="S11" && "S12" in ranks}.distinctBy{it.family}
    }
    fun substitutes(fig:String):List<Exercise>{
        val e=exercises.getValue(fig)
        val ids=e.roles.getValue("Male").prime.toSet()
        return catalog.exercises.filter{it.fig!=fig && it.roles.getValue("Male").prime.any(ids::contains)}
            .sortedByDescending { it.roles.getValue("Male").prime.count(ids::contains) }
    }
    fun exportForSync():JSONObject {
        val current=state.value
        val entries=JSONArray()
        for(day in current.history){
            val items=JSONArray()
            for(lift in day.lifts){
                val sets=JSONArray()
                for(s in lift.sets)sets.put(JSONObject().put("kg",s.kg).put("reps",s.reps).put("done",s.done).put("warmup",s.warmup))
                items.put(JSONObject().put("fig",lift.fig).put("id",lift.id).put("goal",lift.goal)
                    .put("targetKg",lift.targetKg).put("targetNote",lift.targetNote).put("sets",sets))
            }
            entries.put(JSONObject().put("date",day.date).put("template",day.template).put("dayIndex",day.ordinal)
                .put("title",day.title).put("volumeKg",kgText(day.volume)).put("items",items)
                .put("ended",day.ended).put("doneStretches",JSONArray(day.doneStretches.sorted())))
        }
        val noteItems=JSONArray()
        current.notes.forEach{(fig,cue)->noteItems.put(JSONObject().put("fig",fig).put("cue",cue))}
        return JSONObject().put("sessions",entries).put("notes",noteItems)
    }
    private fun parseSessionJson(o:JSONObject):Session? {
        val date=o.optString("date").trim()
        if(date.isEmpty() || runCatching{LocalDate.parse(date)}.isFailure)return null
        val itemsArr=o.optJSONArray("items") ?: JSONArray()
        val lifts=buildList {
            for(i in 0 until itemsArr.length()){
                val item=itemsArr.optJSONObject(i) ?: continue
                val fig=item.optString("fig")
                if(fig !in exercises)continue
                val setsArr=item.optJSONArray("sets") ?: JSONArray()
                val parsedSets=buildList {
                    for(j in 0 until setsArr.length()){
                        val s=setsArr.optJSONObject(j) ?: continue
                        val line=SetLine(s.optString("kg"),s.optString("reps"),s.optBoolean("done",false),s.optBoolean("warmup",false))
                        add(if(line.done && !line.valid) line.copy(done=false) else line)
                    }
                }.ifEmpty { listOf(SetLine()) }
                val id=item.optString("id").ifBlank{UUID.randomUUID().toString()}
                add(Lift(fig,item.optString("goal").ifBlank{"8-12"},parsedSets,id,item.optString("targetKg"),item.optString("targetNote")))
            }
        }
        val stretchesArr=o.optJSONArray("doneStretches") ?: JSONArray()
        val doneStretches=buildSet {
            for(i in 0 until stretchesArr.length()){
                val sid=stretchesArr.optString(i).trim()
                if(sid.isNotEmpty())add(sid)
            }
        }
        return Session(date,o.optString("template"),o.optInt("dayIndex",0),
            o.optString("title").ifBlank{"自由训练"},lifts,doneStretches,
            o.optBoolean("ended",state.value.days[date]?.let{it.ended && it.lifts.map(Lift::id)==lifts.map(Lift::id)} ?: false))
    }
    @Synchronized fun mergeRemote(sessions:List<Session>,notesMap:Map<String,String>):Int {
        val old=state.value
        val validSessions=sessions.filter{runCatching{LocalDate.parse(it.date)}.isSuccess && it.lifts.all{l->l.fig in exercises && l.sets.isNotEmpty() && l.sets.all{s->!s.done || s.valid}}}
        val nextDays=old.days.toMutableMap()
        validSessions.forEach{nextDays[it.date]=it}
        val nextNotes=old.notes.toMutableMap()
        notesMap.forEach{(fig,cue)->
            if(fig in exercises){
                val cleaned=cue.trim()
                if(cleaned.isBlank()){nextNotes.remove(fig);book.clearNote(fig)}
                else {nextNotes[fig]=cleaned;if(!redFlag(cleaned))book.save(fig,cleaned)}
            }
        }
        state.value=old.copy(days=nextDays,notes=nextNotes)
        queue {
            db.runInTransaction {
                validSessions.forEach(::persist)
                notesMap.forEach{(fig,cue)->
                    if(fig in exercises)dao.note(noteRow(fig,cue))
                }
            }
        }
        return validSessions.size
    }
    @Synchronized fun importDiaryJson(raw:String):Int {
        val root=JSONObject(raw)
        val sessionsArr=root.optJSONArray("sessions") ?: JSONArray()
        val parsedSessions=buildList {
            for(i in 0 until sessionsArr.length()){
                sessionsArr.optJSONObject(i)?.let(::parseSessionJson)?.let(::add)
            }
        }
        val parsedNotes=mutableMapOf<String,String>()
        root.optJSONObject("notes")?.let { obj->
            obj.keys().forEach{fig->if(fig in exercises)parsedNotes[fig]=obj.optString(fig)}
        }
        root.optJSONArray("noteItems")?.let { arr->
            for(i in 0 until arr.length()){
                val item=arr.optJSONObject(i) ?: continue
                val fig=item.optString("fig")
                if(fig in exercises)parsedNotes[fig]=item.optString("cue")
            }
        }
        root.optString("model").takeIf{it=="Male"||it=="Female"}?.let{book.sex=it}
        root.optJSONArray("favorites")?.let{arr->
            val favs=buildSet { for(i in 0 until arr.length())arr.optString(i).takeIf{it in exercises}?.let(::add) }
            book.favorites=favs
        }
        root.optJSONArray("recent")?.let{arr->
            val rec=buildList { for(i in 0 until arr.length())arr.optString(i).takeIf{it in exercises}?.let(::add) }
            if(rec.isNotEmpty())book.setRecent(rec)
        }
        root.optJSONArray("customDays")?.objects()?.forEach { row->
            runCatching{parseDay(row)}.getOrNull()?.let{(key,day)->setDay(key.first,key.second,day)}
        }
        return mergeRemote(parsedSessions,parsedNotes)
    }
}
val Stretch.family get()=when(id){
    "S01","S02"->"胸"
    "S03","S04"->"背"
    "S05","S06"->"肩"
    "S07","S08"->"上臂前"
    "S09","S10"->"上臂后"
    "S11","S12"->"腿前"
    "S13","S14"->"腿后"
    "S15","S16"->"小腿"
    else->id
}

data class RegionSummary(
    val region:String,
    val sessions:Int,
    val completedSets:Int,
    val plannedSets:Int,
    val liftCount:Int,
    val volumeGrams:Long
)

fun Session.regionBreakdown(exercises:Map<String,Exercise>):List<RegionSummary>{
    val active=lifts.filter{it.completed>0}.ifEmpty{lifts}
    if(active.isEmpty())return emptyList()
    return active.groupBy{exercises[it.fig]?.region.orEmpty()}
        .filterKeys{it.isNotEmpty()}
        .map{(region,items)->
            RegionSummary(
                region=region,
                sessions=1,
                completedSets=items.sumOf(Lift::completed),
                plannedSets=items.sumOf{it.workingTotal},
                liftCount=items.size,
                volumeGrams=items.sumOf{it.sets.sumOf(SetLine::grams)}
            )
        }
        .sortedWith(compareByDescending<RegionSummary>{it.completedSets}.thenByDescending{it.liftCount}.thenBy{it.region})
}

fun List<Session>.monthlyRegionStats(exercises:Map<String,Exercise>):List<RegionSummary>{
    val completed=filter{it.count>0}
    if(completed.isEmpty())return emptyList()
    val daySets=mutableMapOf<String,Int>()
    val planned=mutableMapOf<String,Int>()
    val liftsMap=mutableMapOf<String,Int>()
    val volMap=mutableMapOf<String,Long>()
    val daysMap=mutableMapOf<String,Int>()
    for(sess in completed){
        for(r in sess.regionBreakdown(exercises)){
            daysMap[r.region]=(daysMap[r.region]?:0)+1
            daySets[r.region]=(daySets[r.region]?:0)+r.completedSets
            planned[r.region]=(planned[r.region]?:0)+r.plannedSets
            liftsMap[r.region]=(liftsMap[r.region]?:0)+r.liftCount
            volMap[r.region]=(volMap[r.region]?:0L)+r.volumeGrams
        }
    }
    return daysMap.keys.map{region->
        RegionSummary(
            region=region,
            sessions=daysMap.getValue(region),
            completedSets=daySets.getValue(region),
            plannedSets=planned.getValue(region),
            liftCount=liftsMap.getValue(region),
            volumeGrams=volMap.getValue(region)
        )
    }.sortedWith(compareByDescending<RegionSummary>{it.sessions}.thenByDescending{it.completedSets}.thenBy{it.region})
}

fun Session.regionCalendarLabel(exercises:Map<String,Exercise>):String{
    return regionBreakdown(exercises).take(2).joinToString("·"){r->
        when(r.region){
            "手臂"->"臂"
            "核心"->"核"
            else->r.region
        }
    }
}

data class RegionLoad(val region:String,val workingSets7d:Int,val daysSinceLast:Int?,val status:String)

fun Diary.rolling7DayLoad(exercises:Map<String,Exercise>):List<RegionLoad>{
    val today=runCatching{LocalDate.parse(date)}.getOrNull() ?: return emptyList()
    val start7=today.minusDays(6)
    val start28=today.minusDays(27)
    val sets7=mutableMapOf<String,Int>()
    val lastDate=mutableMapOf<String,LocalDate>()
    for(sess in history){
        if(sess.count<=0)continue
        val d=runCatching{LocalDate.parse(sess.date)}.getOrNull() ?: continue
        if(d.isAfter(today) || d.isBefore(start28))continue
        for(lift in sess.lifts){
            val doneWorking=lift.completed
            if(doneWorking<=0)continue
            val region=exercises[lift.fig]?.region ?: continue
            if(!d.isBefore(start7)) sets7[region]=(sets7[region]?:0)+doneWorking
            val prev=lastDate[region]
            if(prev==null || d.isAfter(prev)) lastDate[region]=d
        }
    }
    return listOf("胸","背","肩","腿","臀","手臂","核心").map{region->
        val count=sets7[region]?:0
        val ago=lastDate[region]?.let{java.time.temporal.ChronoUnit.DAYS.between(it,today).toInt()}
        val status=when{
            ago!=null && ago<=1 -> "恢复中"
            count>=10 -> "达标"
            count>0 -> "可加练"
            else -> "待练"
        }
        RegionLoad(region,count,ago,status)
    }
}

data class ExercisePoint(
    val date:String,
    val bestKg:Double,
    val bestReps:Int,
    val est1RmKg:Double,
    val volumeGrams:Long,
    val sets:Int
)

data class ExercisePersonalStats(
    val fig:String,
    val lastDate:String,
    val lastBestLabel:String,
    val best1RmKg:Double,
    val bestWeightKg:Double,
    val sessions:Int,
    val points:List<ExercisePoint>
)

fun Diary.exerciseStats(fig:String):ExercisePersonalStats?{
    val points=buildList {
        for(sess in history.asReversed()){
            val done=sess.lifts.filter{it.fig==fig}.flatMap{it.sets}.filter{it.done && !it.warmup && it.valid}
            if(done.isEmpty())continue
            val bestSet=done.maxByOrNull{s->
                val kg=s.kg.toDoubleOrNull()?:0.0
                val reps=s.reps.toIntOrNull()?:0
                if(kg>0.0) (if(reps<=1) kg else kg*(1.0+reps/30.0)) else reps.toDouble()*0.001
            } ?: continue
            val kg=bestSet.kg.toDoubleOrNull()?:0.0
            val reps=bestSet.reps.toIntOrNull()?:0
            val est1rm=if(kg>0.0) (if(reps<=1) kg else kg*(1.0+reps/30.0)) else 0.0
            add(ExercisePoint(
                date=sess.date,
                bestKg=kg,
                bestReps=reps,
                est1RmKg=est1rm,
                volumeGrams=done.sumOf(SetLine::grams),
                sets=done.size
            ))
        }
    }
    if(points.isEmpty())return null
    val latest=points.last()
    val latestKg=latest.bestKg.toBigDecimal().stripTrailingZeros().toPlainString()
    val lastLabel=if(latest.bestKg>0.0) "$latestKg×${latest.bestReps}" else "自重×${latest.bestReps}"
    return ExercisePersonalStats(
        fig=fig,
        lastDate=latest.date,
        lastBestLabel=lastLabel,
        best1RmKg=points.maxOf{it.est1RmKg},
        bestWeightKg=points.maxOf{it.bestKg},
        sessions=points.size,
        points=points.takeLast(12)
    )
}

fun Diary.localDigest28d(exercises:Map<String,Exercise>):String{
    val today=runCatching{LocalDate.parse(date)}.getOrNull() ?: return ""
    val cutoff=today.minusDays(27)
    val recent=history.filter{s->
        s.count>0 && runCatching{LocalDate.parse(s.date)}.getOrNull()?.let{!it.isBefore(cutoff) && !it.isAfter(today)}==true
    }
    if(recent.isEmpty())return "近28天暂无已完成训练。"
    val regionSets=recent.monthlyRegionStats(exercises).take(5).joinToString("、"){"${it.region}${it.completedSets}组"}
    val topLifts=recent.flatMap{it.lifts}.filter{it.completed>0}
        .groupBy{it.fig}.entries.sortedByDescending{it.value.sumOf(Lift::completed)}.take(4)
        .mapNotNull{(fig,listL)->
            val ex=exercises[fig] ?: return@mapNotNull null
            val best=listL.flatMap{it.sets}.filter{it.done && !it.warmup && it.valid}.maxByOrNull{it.grams}
            if(best!=null) "${ex.zh}${best.kg}kg×${best.reps}" else ex.zh
        }.joinToString("、")
    return buildString {
        append("近28天共练 ${recent.size} 天")
        if(regionSets.isNotEmpty())append("，部位有效组：$regionSets")
        if(topLifts.isNotEmpty())append("；高频动作：$topLifts")
        append("。")
    }
}

data class AiPlanCitation(val source:String,val section:String,val locator:String,val excerpt:String)
data class AiPlanWebSource(val title:String,val url:String,val domain:String,val snippet:String)
data class AiPlanItem(
    val fig:String,
    val name:String,
    val equipment:String,
    val sets:Int,
    val reps:String,
    val intensityPct:Double,
    val rpe:String,
    val basis1RmKg:Double,
    val recommendedKg:String,
    val weightNote:String,
    val cue:String
)
data class AiPlanDay(
    val week:Int,
    val dayIndex:Int,
    val phase:String,
    val title:String,
    val focus:String,
    val items:List<AiPlanItem>
)
data class AiPlan(
    val id:String,
    val name:String,
    val goalTag:String,
    val weeks:Int,
    val summary:String,
    val principle:String,
    val createdAt:String,
    val days:List<AiPlanDay>,
    val citations:List<AiPlanCitation> = emptyList(),
    val webSources:List<AiPlanWebSource> = emptyList()
)

fun buildAiTargetNote(item:AiPlanItem, phase:String=""):String {
    val pctText=if(item.intensityPct in 30.0..105.0){
        val r=Math.round(item.intensityPct*10.0)/10.0
        if(kotlin.math.abs(r-Math.round(r))<0.05) "${Math.round(r)}% 1RM" else "${r}% 1RM"
    } else ""
    return when{
        item.recommendedKg.isNotBlank() -> listOf(
            "推荐 ${item.recommendedKg} kg",
            pctText,
            phase.takeIf{it.isNotBlank()}.orEmpty()
        ).filter{it.isNotBlank()}.joinToString(" · ")
        item.weightNote.isNotBlank() -> item.weightNote
        else -> listOf(item.rpe.ifBlank{"RPE 8"}, "首组试重").joinToString(" · ")
    }
}

fun AiPlanDay.toSession(date:String, plan:AiPlan):Session = Session(
    date=date,
    template="",
    ordinal=dayIndex,
    title=if(plan.weeks>1)"W$week · $title" else title,
    lifts=items.map{it->
        Lift(
            fig=it.fig,
            goal=it.reps.ifBlank{"8-12"},
            sets=List(it.sets.coerceIn(1,12)){SetLine()},
            targetKg=it.recommendedKg,
            targetNote=buildAiTargetNote(it, phase)
        )
    }
)

fun Diary.historyStatsJson(exercises:Map<String,Exercise>):JSONArray {
    val arr=JSONArray()
    val figs=history.flatMap{it.lifts}.filter{it.completed>0}.map{it.fig}.distinct()
    for(fig in figs){
        val ex=exercises[fig] ?: continue
        val st=exerciseStats(fig) ?: continue
        arr.put(JSONObject()
            .put("fig",fig)
            .put("name",ex.zh)
            .put("est_1rm_kg",Math.round(st.best1RmKg*10.0)/10.0)
            .put("best_weight_kg",Math.round(st.bestWeightKg*10.0)/10.0)
            .put("last_best",st.lastBestLabel)
            .put("sessions",st.sessions))
    }
    return arr
}

fun Diary.rolling7dSummary(exercises:Map<String,Exercise>):String =
    rolling7DayLoad(exercises).joinToString("，"){it->
        val ago=when(it.daysSinceLast){null->"未练";0->"今天";1->"昨天";else->"${it.daysSinceLast}天前"}
        "${it.region}${it.workingSets7d}组($ago)"
    }

private fun aiPlanToJson(p:AiPlan):JSONObject = JSONObject()
    .put("id",p.id)
    .put("name",p.name)
    .put("goalTag",p.goalTag)
    .put("weeks",p.weeks)
    .put("summary",p.summary)
    .put("principle",p.principle)
    .put("createdAt",p.createdAt)
    .put("days",JSONArray(p.days.map{d->
        JSONObject()
            .put("week",d.week)
            .put("dayIndex",d.dayIndex)
            .put("phase",d.phase)
            .put("title",d.title)
            .put("focus",d.focus)
            .put("items",JSONArray(d.items.map{it->
                JSONObject()
                    .put("fig",it.fig)
                    .put("name",it.name)
                    .put("equipment",it.equipment)
                    .put("sets",it.sets)
                    .put("reps",it.reps)
                    .put("intensityPct",it.intensityPct)
                    .put("rpe",it.rpe)
                    .put("basis1RmKg",it.basis1RmKg)
                    .put("recommendedKg",it.recommendedKg)
                    .put("weightNote",it.weightNote)
                    .put("cue",it.cue)
            }))
    }))
    .put("citations",JSONArray(p.citations.map{c->
        JSONObject().put("source",c.source).put("section",c.section).put("locator",c.locator).put("excerpt",c.excerpt)
    }))
    .put("webSources",JSONArray(p.webSources.map{w->
        JSONObject().put("title",w.title).put("url",w.url).put("domain",w.domain).put("snippet",w.snippet)
    }))

private fun parseAiPlan(o:JSONObject):AiPlan? = runCatching {
    val days=o.optJSONArray("days")?.objects()?.map{d->
        val items=d.optJSONArray("items")?.objects()?.map{it->
            AiPlanItem(
                fig=it.getString("fig"),
                name=it.optString("name"),
                equipment=it.optString("equipment"),
                sets=it.optInt("sets",3),
                reps=it.optString("reps","8-12"),
                intensityPct=it.optDouble("intensityPct",0.0),
                rpe=it.optString("rpe","RPE 8"),
                basis1RmKg=it.optDouble("basis1RmKg",0.0),
                recommendedKg=it.optString("recommendedKg"),
                weightNote=it.optString("weightNote"),
                cue=it.optString("cue")
            )
        }.orEmpty()
        AiPlanDay(
            week=d.optInt("week",1),
            dayIndex=d.optInt("dayIndex",0),
            phase=d.optString("phase"),
            title=d.optString("title"),
            focus=d.optString("focus"),
            items=items
        )
    }.orEmpty()
    val cits=o.optJSONArray("citations")?.objects()?.map{c->
        AiPlanCitation(c.optString("source"),c.optString("section"),c.optString("locator"),c.optString("excerpt"))
    }.orEmpty()
    val webs=o.optJSONArray("webSources")?.objects()?.map{w->
        AiPlanWebSource(w.optString("title"),w.optString("url"),w.optString("domain"),w.optString("snippet"))
    }.orEmpty()
    AiPlan(
        id=o.getString("id"),
        name=o.optString("name"),
        goalTag=o.optString("goalTag"),
        weeks=o.optInt("weeks",1),
        summary=o.optString("summary"),
        principle=o.optString("principle"),
        createdAt=o.optString("createdAt"),
        days=days,
        citations=cits,
        webSources=webs
    )
}.getOrNull()
