package com.zane.workout.featureatlas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

@Composable private fun Fold(title:String, content:@Composable ()->Unit){
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Paper.canvas)
            .padding(horizontal=14.dp)
    ){
        Row(
            Modifier.fillMaxWidth().clickable{expanded=!expanded}.heightIn(min=48.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Text(title,style=Paper.subtitle.copy(fontSize=14.5.sp),modifier=Modifier.weight(1f))
            Text(if(expanded)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
        }
        AnimatedVisibility(
            visible=expanded,
            enter=expandVertically(spring(dampingRatio=0.86f,stiffness=480f))+fadeIn(),
            exit=shrinkVertically()+fadeOut()
        ){
            Column(Modifier.padding(bottom=12.dp)){
                content()
            }
        }
    }
}

@Composable internal fun FaultExplanation(fault:Fault){
    listOf("为什么" to fault.why,"怎么改" to fault.cue,"复查" to fault.check).forEach { (label,body)->
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){
            Text(label,style=Paper.caption,color=Paper.positive,modifier=Modifier.width(54.dp).alignByBaseline())
            Text(body,style=if(label=="怎么改")Paper.subtitle else Paper.label,
                modifier=Modifier.weight(1f).alignByBaseline())
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable internal fun LessonNotes(
    e:Exercise,
    activeStep:Int=-1,
    openFault:(Int)->Unit,
    seek:(Float)->Unit,
    focusMuscle:()->Unit
){
    val lesson=e.lesson
    val coach=LocalCoach.current
    val haptic=LocalHapticFeedback.current
    var answer by rememberSaveable(e.fig){mutableStateOf<Observation?>(null)}

    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(e.zh=="杠铃卧推"){
            Text(
                "先用轻杆试好保护杆高度，或请人保护。",
                style=Paper.caption,
                color=Paper.muted,
                modifier=Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Paper.inset)
                    .padding(horizontal=12.dp,vertical=8.dp)
            )
        }
        // Interactive step rows synchronized bidirectionally with 3D timeline
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Paper.canvas)
                .padding(6.dp),
            verticalArrangement=Arrangement.spacedBy(4.dp)
        ){
            lesson.steps.forEachIndexed { i,step->
                val active=i==activeStep
                val bg by animateColorAsState(
                    targetValue=if(active) Paper.tint else Color.Transparent,
                    animationSpec=spring(stiffness=Spring.StiffnessMedium),
                    label="step_bg_$i"
                )
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .clickable{
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            seek(LessonPhaseSync.progressForStep(i,lesson.steps.size))
                        }
                        .padding(horizontal=10.dp,vertical=9.dp),
                    verticalAlignment=Alignment.Top
                ){
                    Box(
                        Modifier.padding(top=3.dp).width(3.dp).height(16.dp).clip(Paper.pill)
                            .background(if(active) Paper.positive else Color.Transparent)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        (i+1).toString().padStart(2,'0'),
                        style=Paper.number.copy(fontWeight=if(active) FontWeight.SemiBold else FontWeight.Normal),
                        color=if(active) Paper.positive else Paper.tertiary,
                        modifier=Modifier.width(24.dp).alignByBaseline()
                    )
                    Text(
                        step.title,
                        style=Paper.subtitle.copy(fontSize=14.5.sp),
                        color=if(active) Paper.positive else Paper.ink,
                        modifier=Modifier.width(48.dp).alignByBaseline()
                    )
                    Text(
                        step.body,
                        style=Paper.label.copy(fontSize=14.sp,lineHeight=20.sp),
                        color=Paper.ink,
                        modifier=Modifier.weight(1f).alignByBaseline()
                    )
                }
            }
        }

        // Self-check block
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Paper.canvas)
                .padding(14.dp)
        ){
            Text("这一组 · 自查",style=Paper.eyebrow,color=Paper.positive)
            Text(lesson.question,style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.padding(top=5.dp,bottom=10.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Observation.entries.forEach { option->
                    OutlineAction(option.label,answer==option,Modifier.weight(1f),fillWidth=true){answer=option}
                }
            }
            AnimatedVisibility(visible=answer!=null){
                answer?.let{choice->
                    Column(Modifier.padding(top=8.dp)){
                        if(choice==Observation.YES)Text(lesson.mistake,style=Paper.label,modifier=Modifier.padding(bottom=6.dp))
                        Text(lesson.response(choice),style=Paper.label)
                        QuietAction("带着这次观察去纠偏 ›",color=Paper.positive){coach(e.fig+":"+choice.name)}
                    }
                }
            }
        }

        // Deep-dive collapsible blocks
        Fold("易错点"){
            lesson.faults.forEachIndexed { i,fault->
                if(i>0) Rule()
                Row(
                    Modifier.fillMaxWidth().clickable{openFault(i)}.heightIn(min=48.dp).padding(vertical=8.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Column(Modifier.weight(1f)){
                        Text(fault.label,style=Paper.subtitle.copy(fontSize=14.5.sp))
                        Text(fault.cue,style=Paper.caption.copy(fontSize=13.sp),color=Paper.positive,modifier=Modifier.padding(top=2.dp))
                    }
                    Text("›",style=Paper.title,color=Paper.muted,modifier=Modifier.padding(start=10.dp))
                }
            }
        }
        Fold("动作原理"){
            Text(e.direction,style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
            Text(lesson.reason,style=Paper.label,modifier=Modifier.padding(vertical=6.dp))
            Text(lesson.variation,style=Paper.label)
            QuietAction("定位主练肌 ›",color=Paper.positive,onClick=focusMuscle)
        }
        Fold("教材依据"){
            Text(lesson.reading.scope,style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
            Text(lesson.reading.summary,style=Paper.label,modifier=Modifier.padding(vertical=6.dp))
            Text(lesson.reading.reference,style=Paper.caption,color=Paper.muted)
            BookRows(e)
            Spacer(Modifier.height(6.dp))
            Fold("什么时候增加难度？"){
                Text(lesson.progression.summary,style=Paper.label)
                Text(lesson.progression.reference,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=6.dp))
            }
        }
    }
}
