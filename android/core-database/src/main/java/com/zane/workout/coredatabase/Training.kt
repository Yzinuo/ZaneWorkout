package com.zane.workout.coredatabase

import android.content.Context
import androidx.room.Room
import com.zane.workout.coredatabase.TrainingDb.*
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.objects()=List(length()){getJSONObject(it)}
private fun JSONArray.numbers()=List(length()){getInt(it)}
data class SetLine(val kg:String="",val reps:String="",val done:Boolean=false) {
    val valid get()=kg.toBigDecimalOrNull()?.signum()?.let{it>=0}==true && (reps.toIntOrNull()?:0)>0
    val grams get()=if(done && valid) kg.toBigDecimal().movePointRight(3).toLong()*reps.toLong() else 0L
    fun toggle(reference:SetLine):SetLine {
        if(done)return copy(done=false)
        val filled=SetLine(kg.ifEmpty{reference.kg},reps.ifEmpty{reference.reps},true)
        return if(filled.valid)filled.copy(kg=filled.kg.toBigDecimal().stripTrailingZeros().toPlainString(),
            reps=filled.reps.toInt().toString()) else this
    }
}
fun kgText(grams:Long)=grams.toBigDecimal().movePointLeft(3).stripTrailingZeros().toPlainString()
data class Lift(val fig:String,val goal:String="8-12",val sets:List<SetLine> = List(3){SetLine()},
                val id:String=UUID.randomUUID().toString()){
    val completed get()=sets.count { it.done }
    val written get()=sets.any{it.kg.isNotEmpty() || it.reps.isNotEmpty()}
}
data class Session(val date:String,val template:String="",val ordinal:Int=0,val title:String="自由训练",
                   val lifts:List<Lift> = emptyList(),val doneStretches:Set<String> = emptySet()){
    val volume get()=lifts.sumOf { it.sets.sumOf(SetLine::grams) }
    val count get()=lifts.sumOf(Lift::completed)
    fun change(next:Lift)=copy(lifts=lifts.map {if(it.id==next.id)next else it})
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
data class Diary(val date:String,val days:Map<String,Session>,val notes:Map<String,String>,val failed:Boolean=false){
    val today get()=days[date]?:Session(date)
    val history get()=days.values.sortedByDescending{it.date}
    fun last(fig:String)=history.asSequence().filter{it.date<date}.flatMap { it.lifts.asReversed() }
        .firstOrNull{it.fig==fig && it.completed>0}?.sets.orEmpty().filter{it.done}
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
                for(s in lift.sets)sets.put(JSONObject().put("kg",s.kg).put("reps",s.reps).put("done",s.done))
                items.put(JSONObject().put("fig",lift.fig).put("id",lift.id).put("goal",lift.goal).put("sets",sets))
            }
            entries.put(JSONObject().put("date",day.date).put("template",day.template).put("dayIndex",day.ordinal)
                .put("title",day.title).put("volumeKg",kgText(day.volume)).put("items",items)
                .put("doneStretches",JSONArray(day.doneStretches.sorted())))
        }
        return JSONObject().put("version",1).put("sessions",entries).put("notes",JSONObject(notes))
            .put("model",book.sex).put("favorites",JSONArray(book.favorites)).put("recent",JSONArray(book.recent())).toString(2)
    }
}

class Training private constructor(private val context:Context,val db:TrainingDb,val catalog:Catalog){
    companion object {
        @Volatile private var instance:Training?=null
        fun open(context:Context):Training=instance ?: synchronized(this) {
            instance ?: create(context,Room.databaseBuilder(context.applicationContext,TrainingDb::class.java,"training.db")
                .addMigrations(TrainingDb.MIGRATION_1_2).build())
                .also {instance=it}
        }
        fun create(context:Context,db:TrainingDb)=Training(context.applicationContext,db,loadCatalog(context.assets))
    }
    val book=Notebook(context)
    private val dao=db.store()
    private val writer=Executors.newSingleThreadExecutor()
    val exercises=catalog.exercises.associateBy{it.fig}
    private fun read(name:String)=context.assets.open("$name.json").bufferedReader().use{it.readText()}
    private val links=JSONObject(read("stretch_links"))
    private fun noteRow(key:String,value:String)=ExercisePersonalNote().apply {fig=key;cue=value}
    private fun seed(){
        db.runInTransaction {
            val templates=JSONArray(read("workout_templates")).objects()
            val stored=dao.exercises().associateBy{it.fig}
            JSONArray(read("exercises_v1")).objects().forEach { o->
                val key=o.getString("fig")
                if(stored[key]?.json!=o.toString())dao.exercise(ExerciseRecord().apply{fig=key;json=o.toString()})
            }
            if(stored.isEmpty()){
                JSONArray(read("stretches_v1")).objects().forEach { o->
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
    val plans=dao.days().groupBy{it.code}.let { groups->
        dao.templates().map { t->
            Plan(t.code,t.name,t.source,groups.getValue(t.code).map { day->
                val o=JSONObject(day.json)
                PlanDay(o.getString("title"),o.getJSONArray("items").objects().map {
                    Prescription(it.getString("fig"),it.getInt("sets"),it.getString("reps"),
                        "表"+it.getInt("sheet")+" · 第"+it.getInt("row")+"行  "+it.getString("original")+"\n"+it.getString("groupSets").replace("\n"," "))})
            })
        }
    }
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
            items[d.date].orEmpty().map { i->Lift(i.fig,i.goal,logs.getValue(i.id).map{SetLine(it.weight,it.reps,it.done)},i.id) },
            d.doneStretches.split(',').filter{it.isNotEmpty()}.toSet())}
        return Diary(LocalDate.now().toString(),sessions,dao.notes().filter{it.cue.isNotBlank()}.associate{it.fig to it.cue})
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
    fun awaitWrites(){writer.submit{}.get()}
    fun closeForTest(){awaitWrites();writer.shutdown();db.close()}
    private fun persist(day:Session){
        db.runInTransaction {
            // REPLACE cascades to this date's old items. No other date is touched.
            dao.session(WorkoutSession().apply{
                date=day.date;title=day.title;template=day.template;ordinal=day.ordinal;volumeGrams=day.volume
                doneStretches=day.doneStretches.sorted().joinToString(",")
            })
            day.lifts.forEachIndexed { index,lift->
                dao.item(WorkoutExerciseItem().apply{
                    id=lift.id;date=day.date;fig=lift.fig;position=index;goal=lift.goal
                })
                dao.sets(lift.sets.mapIndexed { i,s->WorkoutSetLog().apply{
                    itemId=lift.id;position=i;weight=s.kg;reps=s.reps;done=s.done
                }})
            }
        }
    }
    fun recommend(day:Session,sex:String):List<Stretch>{
        val active=day.lifts.filter{it.completed>0}.ifEmpty {day.lifts}
        val ranks=mutableMapOf<String,Int>()
        for(lift in active) for(link in links.getJSONObject(lift.fig).getJSONArray(sex).objects()){
            val key=link.getString("id")
            val score=if(link.getJSONArray("prime").length()>0)100 else 10
            ranks[key]=(ranks[key]?:0)+score*maxOf(1,lift.completed)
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
                for(s in lift.sets)sets.put(JSONObject().put("kg",s.kg).put("reps",s.reps).put("done",s.done))
                items.put(JSONObject().put("fig",lift.fig).put("id",lift.id).put("goal",lift.goal).put("sets",sets))
            }
            entries.put(JSONObject().put("date",day.date).put("template",day.template).put("dayIndex",day.ordinal)
                .put("title",day.title).put("volumeKg",kgText(day.volume)).put("items",items)
                .put("doneStretches",JSONArray(day.doneStretches.sorted())))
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
                        val line=SetLine(s.optString("kg"),s.optString("reps"),s.optBoolean("done",false))
                        add(if(line.done && !line.valid) line.copy(done=false) else line)
                    }
                }.ifEmpty { listOf(SetLine()) }
                val id=item.optString("id").ifBlank{UUID.randomUUID().toString()}
                add(Lift(fig,item.optString("goal").ifBlank{"8-12"},parsedSets,id))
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
            o.optString("title").ifBlank{"自由训练"},lifts,doneStretches)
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
                plannedSets=items.sumOf{it.sets.size},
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