package com.zane.workout.featureatlas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

@Composable private fun Fold(title:String, content:@Composable ()->Unit){
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable{expanded=!expanded}.heightIn(min=48.dp),
        verticalAlignment=Alignment.CenterVertically){
        Text(title,style=Paper.subtitle,modifier=Modifier.weight(1f))
        Text(if(expanded)"收起 ▴" else "展开 ▾",style=Paper.caption,color=Paper.positive)
    }
    if(expanded){
        content()
        Spacer(Modifier.height(8.dp))
    }
    Rule()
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

@Composable internal fun LessonNotes(e:Exercise, animated:Boolean, openFault:(Int)->Unit,
                                      seek:(Float)->Unit, focusMuscle:()->Unit){
    val lesson=e.lesson
    val coach=LocalCoach.current
    var answer by rememberSaveable(e.fig){mutableStateOf<Observation?>(null)}
    val safety=if(e.zh=="杠铃卧推")"先用轻杆试好保护杆高度，或请人保护。" else ""
    Text(safety+"锐痛、麻木、放射痛或弹响伴痛，立即停练并咨询运动医学医生。",
        style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(vertical=10.dp))
    Rule()
    lesson.steps.forEachIndexed { i,step->
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp)){
            Text((i+1).toString().padStart(2,'0'),style=Paper.number,color=Paper.positive,
                modifier=Modifier.width(27.dp).alignByBaseline())
            Text(step.title,style=Paper.subtitle,modifier=Modifier.width(48.dp).alignByBaseline())
            Text(step.body,style=Paper.label,modifier=Modifier.weight(1f).alignByBaseline())
        }
        Rule()
    }
    if(animated){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlineAction("看起点",modifier=Modifier.weight(1f),fillWidth=true){seek(0f)}
            OutlineAction("看发力位",modifier=Modifier.weight(1f),fillWidth=true){seek(.5f)}
        }
        Rule()
    }
    Text("这一组 · 自查",style=Paper.caption,color=Paper.positive,modifier=Modifier.padding(top=14.dp))
    Text(lesson.question,style=Paper.subtitle,modifier=Modifier.padding(vertical=6.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Observation.entries.forEach { option->
            OutlineAction(option.label,answer==option,Modifier.weight(1f),fillWidth=true){answer=option}
        }
    }
    answer?.let{choice->
        if(choice==Observation.YES)Text(lesson.mistake,style=Paper.label,modifier=Modifier.padding(top=8.dp))
        Text(lesson.response(choice),style=Paper.label,modifier=Modifier.padding(top=8.dp))
        QuietAction("带着这次观察去纠偏 ›",color=Paper.positive){coach(e.fig+":"+choice.name)}
    }
    Spacer(Modifier.height(8.dp))
    Rule()
    Fold("易错点"){
        lesson.faults.forEachIndexed { i,fault->
            Row(Modifier.fillMaxWidth().clickable{openFault(i)}.heightIn(min=48.dp).padding(vertical=8.dp),
                verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(fault.label,style=Paper.subtitle)
                    Text(fault.cue,style=Paper.label,color=Paper.positive)
                }
                Text("›",style=Paper.title,color=Paper.muted,modifier=Modifier.padding(start=10.dp))
            }
        }
    }
    Fold("动作原理"){
        Text(e.direction,style=Paper.caption,color=Paper.positive)
        Text(lesson.reason,style=Paper.label,modifier=Modifier.padding(vertical=6.dp))
        Text(lesson.variation,style=Paper.label)
        QuietAction("定位主练肌 ›",color=Paper.positive,onClick=focusMuscle)
    }
    Fold("教材依据"){
        Text(lesson.reading.scope,style=Paper.caption,color=Paper.positive)
        Text(lesson.reading.summary,style=Paper.label,modifier=Modifier.padding(vertical=6.dp))
        Text(lesson.reading.reference,style=Paper.caption,color=Paper.muted)
        BookRows(e)
        Fold("什么时候增加难度？"){
            Text(lesson.progression.summary,style=Paper.label)
            Text(lesson.progression.reference,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(vertical=6.dp))
        }
    }
}
