package com.zane.workout.featureworkout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.*
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*

import androidx.compose.ui.draw.clip
import com.zane.workout.coreanatomy3d.AnatomyStage

@Composable internal fun StretchDetail(
    t:Training,
    start:Stretch,
    done:Boolean=false,
    onToggleDone:(()->Unit)?=null,
    onNext:(()->Unit)?=null
){
    var s by remember(start) { mutableStateOf(start) }
    val sex=t.book.sex
    val nodes=t.catalog.nodes.getValue(sex)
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
                modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                    .background(Paper.action,Paper.corner).padding(horizontal=10.dp,vertical=5.dp))
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top=14.dp,bottom=8.dp)){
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
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                if(onToggleDone!=null){
                    OutlineAction(if(done)"✓ 已完成" else "标记完成",selected=done,
                        activeColor=Paper.positive,onClick=onToggleDone)
                }
                Spacer(Modifier.weight(1f))
                if(onNext!=null){
                    PrimaryAction("下一项 ›",onClick=onNext)
                }
            }
        }
    }
}