package com.zane.workout.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zane.workout.coredatabase.*
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    @Test fun manualFinishSurvivesReopeningAndBackup(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="free-training-"+UUID.randomUUID()
        fun open()=Training.create(ctx,Room.databaseBuilder(ctx,TrainingDb::class.java,name).build())
        var t=open()
        try{
            val work=SetLine("60","8",done=true)
            val warmup=work.copy(warmup=true)
            val lift=Lift(t.exercises.keys.first(),sets=listOf(warmup,work,SetLine(),SetLine()))
            val day=Session("2026-12-02",lifts=listOf(lift))
            assertFalse(day.change(lift.trimEmptyTail()).finished)
            val saved=day.finishFree()
            assertEquals(listOf(warmup,work),saved.lifts.single().sets)
            assertEquals(1,saved.count)
            assertTrue(saved.finished)
            assertFalse(saved.append(Lift(lift.fig)).finished)
            assertTrue(day.copy(template="fixed",lifts=listOf(lift.trimEmptyTail())).finished)
            t.edit(saved)
            t.closeForTest()
            t=open()
            assertEquals(saved,t.diary.value.days[day.date])
            val json=t.diary.value.export(t.book)
            t.deleteSession(day.date)
            t.importDiaryJson(json)
            assertEquals(saved,t.diary.value.days[day.date])
            assertTrue(t.reuseSessionToToday(day.date))
            assertFalse(t.diary.value.today.finished)
        } finally {
            t.closeForTest()
            ctx.deleteDatabase(name)
        }
    }

    @Test fun offlineRoundTripAndTargets(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="training-test-"+UUID.randomUUID()
        fun open()=Training.create(ctx,Room.databaseBuilder(ctx,TrainingDb::class.java,name).build())
        var t=open()
        try{
            assertEquals(40,t.db.store().exerciseCount())
            assertEquals(6,t.plans.size)
            assertEquals(23,t.plans.sumOf{it.days.size})
            assertEquals(16,t.stretches.size)
            for(p in t.plans)for(day in p.days)for(item in day.items){
                assertTrue(item.fig in t.exercises)
                assertEquals("8-12",item.reps)
                assertEquals(3,item.sets)
            }
            for(sex in t.catalog.nodes.keys) {
                for(s in t.stretches)assertTrue(s.targets.getValue(sex).all{it in t.catalog.nodes.getValue(sex)})
                var linked=0
                for(fig in t.exercises.keys) {
                    val day=Session("2026-12-10",lifts=listOf(Lift(fig)))
                    if(t.recommend(day,sex).isNotEmpty()) linked++
                }
                assertTrue("linked=$linked",linked>=35)
            }
            val plan=t.plans.first()
            val date="2026-12-10"
            val draft=plan.applyTo(date,0)
            t.refreshDate(date)
            t.edit(draft)
            val lift=draft.lifts.first()
            val replace=t.substitutes(lift.fig).first{it.zh=="杠铃俯身划船"}
            val completed=SetLine("42.5","10").toggle(SetLine())
            assertFalse(SetLine(".","10").toggle(SetLine()).done)
            assertFalse(SetLine("0","0").toggle(SetLine()).done)
            assertTrue(SetLine("0","10").toggle(SetLine()).done)
            val next=draft.change(lift.copy(fig=replace.fig,sets=listOf(completed,SetLine().toggle(completed),SetLine("42.5","10",true))))
            t.edit(next)
            assertEquals(1275000L,t.diary.value.today.volume)
            val regions=next.regionBreakdown(t.exercises)
            assertTrue(regions.isNotEmpty())
            assertEquals("背",regions.first().region)
            assertEquals(3,regions.first().completedSets)
            val stats=listOf(next).monthlyRegionStats(t.exercises)
            assertEquals("背",stats.first().region)
            assertEquals(1,stats.first().sessions)
            assertTrue(next.regionCalendarLabel(t.exercises).contains("背"))
            val mixed=next.copy(lifts=next.lifts+Lift("FIG.002"))
            val stretches=t.recommend(mixed,"Male")
            assertTrue(stretches.any{it.id=="S03"})
            assertFalse(stretches.any{it.id=="S01"})
            assertTrue(t.recommend(Session(date,lifts=listOf(Lift("FIG.002"))),"Female").any{it.id=="S01"})
            assertEquals(850000L,next.change(next.lifts.first().copy(sets=listOf(completed,completed,completed.toggle(SetLine())))).volume)
            t.closeForTest()
            t=open()
            t.refreshDate(date)
            assertEquals(next,t.diary.value.today)
            assertFalse(t.diary.value.failed)
            assertEquals(12,t.db.store().logs().size)
            t.refreshDate("2026-12-11")
            assertEquals(1,t.diary.value.next(plan))
            assertEquals(3,t.diary.value.last(replace.fig).size)
            assertEquals(completed,SetLine().toggle(t.diary.value.last(replace.fig)[0]))
            val blank=t.diary.value.today
            t.edit(blank.copy(lifts=listOf(Lift(replace.fig))))
            t.edit(blank)
            t.awaitWrites()
            assertEquals(12,t.db.store().logs().size)
            assertEquals(2,t.db.store().sessions().size)
            assertEquals(4,t.db.store().items().size)
            val json=JSONObject(t.diary.value.export(t.book))
            assertEquals("1275",json.getJSONArray("sessions").getJSONObject(1).getString("volumeKg"))
            // Verify graded redFlag excludes mild tightness/soreness while preserving acute red flags
            assertFalse(redFlag("肌肉没酸痛感"))
            assertFalse(redFlag("不痛"))
            assertFalse(redFlag("肩前侧有点紧绷发酸"))
            assertFalse(redFlag("关节轻微卡顿不舒服"))
            assertTrue(redFlag("锐痛"))
            assertTrue(redFlag("弹响伴痛"))
            // Verify imported/synced personal notes survive DB close + reopen (C1 fix)
            t.book.clearNote("FIG.001")
            t.mergeRemote(emptyList(),mapOf("FIG.001" to "沉肩后拉"))
            t.toggleStretch(date,"S03")
            t.closeForTest()
            t=open()
            assertEquals("沉肩后拉",t.diary.value.notes["FIG.001"])
            assertEquals("沉肩后拉",t.book.note("FIG.001"))
            assertTrue(t.diary.value.days[date]!!.doneStretches.contains("S03"))
            // Verify Phase C warm-up sets, rolling 7-day load, Epley 1RM, digest, reuse & delete
            val wuDate="2026-12-12"
            t.refreshDate(wuDate)
            val wuSet=SetLine("20","12",done=true,warmup=true)
            val workSet=SetLine("50","10",done=true,warmup=false)
            val wuLift=Lift(replace.fig,sets=listOf(wuSet,workSet))
            val wuSess=Session(wuDate,title="热身校验",lifts=listOf(wuLift))
            t.edit(wuSess)
            assertEquals(1,wuLift.completed)
            assertEquals(1,wuLift.workingTotal)
            assertEquals(500000L,wuSess.volume)
            val load7=t.diary.value.rolling7DayLoad(t.exercises)
            assertEquals(4,load7.first{it.region=="背"}.workingSets7d)
            val pStats=t.diary.value.exerciseStats(replace.fig)!!
            assertEquals(2,pStats.sessions)
            assertTrue(pStats.best1RmKg>60.0)
            assertTrue(t.diary.value.localDigest28d(t.exercises).contains("近28天共练 2 天"))
            t.refreshDate("2026-12-13")
            assertTrue(t.reuseSessionToToday(wuDate))
            assertEquals(0,t.diary.value.today.count)
            t.deleteSession(wuDate)
            t.closeForTest()
            t=open()
            assertNull(t.diary.value.days[wuDate])
        } finally{
            t.closeForTest()
            ctx.deleteDatabase(name)
        }
    }
}