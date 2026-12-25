package com.zane.workout.app

import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zane.workout.coredatabase.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class LessonTest {
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun personalTemplateSurvivesRestartAndLocalBackup(){
        val dbName="plan-"+UUID.randomUUID()
        fun open()=Training.create(ctx,Room.databaseBuilder(ctx,TrainingDb::class.java,dbName).build())
        var t=open()
        try{
            val plan=t.plans.first()
            val original=plan.applyTo("2026-10-03",0)
            val lift=original.lifts.first().copy(goal="6-9",sets=listOf(SetLine("30","8",true),SetLine())).insertWarmup()
            val changed=original.change(lift).move(lift.id,1)
            assertEquals(lift,changed.lifts[1])
            assertEquals(240000L,changed.volume)
            assertEquals(2,lift.workingTotal)
            assertTrue(lift.sets[0].warmup)
            assertEquals(listOf(lift.sets[0],lift.sets[1]),lift.fewerSets().sets)
            assertEquals(1,lift.fewerSets().fewerSets().workingTotal)
            assertFalse(lift.replaceWith("FIG.011").written)
            assertTrue(lift.replaceWith("FIG.011").sets.first().warmup)
            t.edit(changed)
            assertEquals(plan,t.plans.first())
            t.savePlanDay(changed)
            t.closeForTest()
            t=open()
            assertEquals(changed,t.diary.value.days[changed.date])
            val reused=t.plans.first().applyTo("2026-10-09",0)
            assertEquals(changed.lifts.map{it.fig},reused.lifts.map{it.fig})
            assertEquals("6-9",reused.lifts[1].goal)
            assertEquals(List(2){SetLine()},reused.lifts[1].sets)
            assertEquals(plan.days.drop(1),t.plans.first().days.drop(1))
            val backup=t.diary.value.export(t.book)
            t.resetPlanDay(plan.code,0)
            assertEquals(plan,t.plans.first())
            t.importDiaryJson(backup)
            assertEquals("6-9",t.plans.first().days.first().items[1].reps)
            assertFalse(validGoal("10-2"))
            assertTrue(validGoal("12"))
            assertFalse(validGoal("0"))
            assertFalse(validGoal("5-"))
        }finally{t.closeForTest();ctx.deleteDatabase(dbName)}
    }

    @Test fun teachingAndWarmupCoverage(){
        val catalog=loadCatalog(ctx.assets)
        for(e in catalog.exercises){
            assertTrue(e.lesson.question.endsWith("？"))
            val steps=e.lesson.steps
            assertTrue(steps.size in 3..8)
            if(e.zh=="杠铃卧推")assertEquals(8,steps.size)
            assertTrue(steps.all{it.body.length in 1..48 && it.title.isNotBlank()})
            assertTrue(e.lesson.faults.size>=2)
            assertTrue(e.lesson.faults.all{it.why.isNotBlank() && it.check.isNotBlank() && !redFlag(it.cue)})
            assertTrue(e.guides.all{g->e.lesson.faults.any{it.label==g.label}})
            assertTrue(e.lesson.cycle.length>20 && e.lesson.check.length>10 && e.lesson.mistake.length>10)
            assertTrue(e.lesson.reading.reference.contains("PDF 页 "))
            assertTrue(e.lesson.reading.summary.isNotBlank())
            assertEquals(3,Observation.entries.map(e.lesson::response).distinct().size)
            assertFalse(redFlag(e.lesson.question))
            for(sex in catalog.nodes.keys){
                e.lesson.faults.forEach{fault->
                    val nodes=catalog.nodes.getValue(sex)
                    val bound=fault.binding(e.roles.getValue(sex),nodes)
                    assertEquals(fault.muscles.toSet(),bound.compensation.map{nodes.getValue(it).zh}.toSet())
                    assertTrue(bound.prime.none{it in bound.compensation})
                    assertEquals(fault.proof,e.evidenceFor(fault).first())
                }
            }
        }
        // Verify all 16 illustrated PDF stretch plates exist and decode cleanly
        for(i in 1..16){
            val id="S"+i.toString().padStart(2,'0')
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            ctx.assets.open("stretches/$id.webp").use{BitmapFactory.decodeStream(it,null,bounds)}
            assertTrue("$id width=${bounds.outWidth}",bounds.outWidth>=400)
            assertTrue("$id height=${bounds.outHeight}",bounds.outHeight>=400)
        }
    }
}
