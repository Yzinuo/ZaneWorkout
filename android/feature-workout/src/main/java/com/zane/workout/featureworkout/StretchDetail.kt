package com.zane.workout.featureworkout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.*
import com.zane.workout.coreanatomy3d.AnatomyStage
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.delay

@Composable internal fun StretchDetail(
    t:Training,
    start:Stretch,
    done:Boolean=false,
    onToggleDone:(()->Unit)?=null,
    onNext:(()->Unit)?=null,
    nextLabel:String="下一项 ›"
){
    var s by remember(start) { mutableStateOf(start) }
    val sex=t.book.sex
    val nodes=t.catalog.nodes.getValue(sex)
    val haptic=LocalHapticFeedback.current
    val alternate=t.stretches.firstOrNull {it.family==s.family && it!=s}
    val exercise=remember(s,sex){
        val ids=s.targets.getValue(sex)
        val rear=s.family in listOf("背","肩","上臂后","腿后","小腿") || s.id=="S17"
        val fade=if(s.id=="S18")nodes.values.filter{it.zh=="腹直肌鞘"}.map{it.id} else emptyList()
        val cam=CameraPreset(if(rear)180 else if(s.id=="S19")45 else 0,fade)
        val binding=Binding(ids,emptyList(),emptyList(),emptyList(),emptyList(),cam,cam,true)
        t.catalog.exercises.first().copy(fig=s.id,zh=s.title,roles=mapOf(sex to binding))
    }
    var picked by remember(s){mutableStateOf<Int?>(null)}
    var reset by remember {mutableIntStateOf(0)}
    var running by remember(s){mutableStateOf(false)}
    var round by remember(s){mutableIntStateOf(1)}
    var remaining by remember(s){mutableIntStateOf(s.seconds)}
    LaunchedEffect(running,round,s){
        if(!running)return@LaunchedEffect
        while(remaining>0){
            delay(1000L)
            remaining--
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if(round<s.rounds){
            round++
            remaining=s.seconds
        } else {
            running=false
            if(!done && onToggleDone!=null) onToggleDone()
        }
    }
    val timerRatio by animateFloatAsState(
        targetValue=if(s.seconds>0)1f-remaining.toFloat()/s.seconds else 0f,
        animationSpec=tween(240),
        label="stretch_timer"
    )

    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(s.title,style=Paper.title,modifier=Modifier.weight(1f))
        Text(s.dose,style=Paper.number.copy(fontSize=14.sp),color=Paper.ink)
    }
    Row(Modifier.fillMaxWidth().padding(top=2.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(7.dp).background(Paper.positive))
        Spacer(Modifier.width(6.dp))
        Text(s.group,style=Paper.caption.copy(fontSize=13.sp),color=Paper.positive)
    }
    Box(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp*.31f).dp)
        .clip(Paper.card).border(1.dp,Paper.rule,Paper.card)){
        AnatomyStage(exercise,sex,nodes,picked,false,false,reset,0,true,0f,
            onPick={picked=it},onAnimation={},overlay={},preview={
                Text("载入 3D",style=Paper.caption,color=Paper.muted)
            })
        if(alternate!=null){
            Box(Modifier.align(Alignment.TopStart).padding(6.dp).heightIn(min=44.dp).clickable{s=alternate},
                contentAlignment=Alignment.Center){
                Box(Modifier.height(30.dp).clip(Paper.corner).background(Paper.elevated.copy(alpha=.90f))
                    .border(1.dp,Paper.rule,Paper.corner).padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                    Text("换姿势",style=Paper.caption,color=Paper.ink)
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).heightIn(min=44.dp).clickable{picked=null;reset++},
            contentAlignment=Alignment.Center){
            Box(Modifier.height(30.dp).clip(Paper.corner).background(Paper.elevated.copy(alpha=.90f))
                .border(1.dp,Paper.rule,Paper.corner).padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                Text("复位",style=Paper.caption,color=Paper.ink)
            }
        }
        picked?.let{nodes[it]?.zh}?.let { name->
            Text(name,style=Paper.caption.copy(fontSize=13.sp),color=Paper.onAction,
                modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=10.dp)
                    .background(Paper.action,Paper.corner).padding(horizontal=10.dp,vertical=5.dp))
        }
        if(running || remaining<s.seconds || round>1){
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Paper.rule.copy(alpha=0.5f))){
                Box(Modifier.fillMaxWidth(timerRatio.coerceIn(0f,1f)).fillMaxHeight().background(Paper.positive))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top=10.dp).clip(Paper.corner)
        .background(if(running)Paper.tint else Paper.inset)
        .border(1.dp,if(running)Paper.positive.copy(alpha=.5f) else Paper.rule,Paper.corner)
        .heightIn(min=44.dp).clickable{
            if(remaining==0 && round==s.rounds){round=1;remaining=s.seconds;running=true}
            else running=!running
        }.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if(running)Paper.positive else Paper.positive.copy(alpha=0.72f)))
        Spacer(Modifier.width(8.dp))
        val secLabel=remaining.toString().padStart(2,'0')
        Text(
            if(running)"暂停 · 00:$secLabel" else if(remaining<s.seconds)"继续 · 00:$secLabel" else "开始 ${s.seconds}s",
            style=Paper.number.copy(fontSize=13.sp),
            color=if(running)Paper.positive else Paper.ink,
            modifier=Modifier.weight(1f)
        )
        Text("第 $round/${s.rounds} 组",style=Paper.micro,color=Paper.muted)
        if(running || remaining<s.seconds || round>1){
            Spacer(Modifier.width(12.dp))
            Text("重置",style=Paper.caption,color=Paper.muted,
                modifier=Modifier.clickable{running=false;round=1;remaining=s.seconds}.padding(horizontal=4.dp,vertical=8.dp))
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top=12.dp,bottom=8.dp)){
        Text(s.cue,style=MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(10.dp))
        val warn=s.warning.trimEnd('。',' ')
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top){
            Box(Modifier.padding(top=3.dp).width(2.dp).height(16.dp).background(Paper.warning))
            Spacer(Modifier.width(8.dp))
            Text("$warn。痛感即停。",style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),color=Paper.warning)
        }
        Spacer(Modifier.height(12.dp));Rule()
        val ref=when {
            s.source.startsWith("http")->when(s.id){"S17"->"NHS · 臀部拉伸";"S18"->"ACE · Cobra";else->"Royal Marsden · Side stretch"}
            else->s.source.replace(Regex("\\s*·\\s*第\\s*(\\d+)\\s*页")," p.$1")
        }
        Text("$ref · 关节活动表 p.${s.jointPage}",style=Paper.caption,color=Paper.muted,
            modifier=Modifier.padding(top=8.dp))
        if(onToggleDone!=null || onNext!=null){
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(onToggleDone!=null){
                    OutlineAction(
                        text=if(done)"✓ 已完成" else "标记完成",
                        selected=done,
                        activeColor=Paper.positive,
                        visualHeight=48.dp,
                        modifier=Modifier.weight(1f),
                        fillWidth=true,
                        onClick=onToggleDone
                    )
                }
                if(onNext!=null){
                    PrimaryAction(nextLabel,Modifier.weight(1f),onClick=onNext)
                }
            }
        }
    }
}
