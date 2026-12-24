package com.zane.workout.featureworkout

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

@Composable internal fun ColumnScope.PlanEditor(
    draft:Session, exercises:Map<String,Exercise>, editToday:Boolean, canReset:Boolean,
    change:(Session)->Unit, pick:(String)->Unit, reset:()->Unit, commit:(Boolean)->Unit, close:()->Unit
){
    val hasTemplate=draft.template.isNotEmpty()
    val valid=draft.lifts.isNotEmpty() && draft.lifts.all{validGoal(it.goal)}
    val reusable=valid && hasTemplate && draft.lifts.all{it.workingTotal in 1..100}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(if(editToday)"调整今日计划" else "调整课表 · D${draft.ordinal+1}",style=Paper.title,modifier=Modifier.weight(1f))
        QuietAction("取消",modifier=Modifier.widthIn(min=48.dp),align=Alignment.CenterEnd,onClick=close)
    }
    Text(if(editToday)"调整顺序不会改变组记录。目标次数可填 10 或 8-12。"
         else "只改这一训练日的安排，已开始的训练保持不变。",style=Paper.caption,color=Paper.muted)
    Rule()
    LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth()){
        itemsIndexed(draft.lifts,key={_,lift->lift.id}){idx,lift->
            val name=exercises.getValue(lift.fig).zh
            Column{
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text((idx+1).toString().padStart(2,'0'),style=Paper.micro,color=Paper.positive,modifier=Modifier.width(30.dp))
                    Text(name,style=Paper.subtitle,modifier=Modifier.weight(1f))
                    QuietAction("替换",Paper.positive,Alignment.Center,Modifier.width(52.dp)){pick(lift.id)}
                    QuietAction("移除",Paper.warning,Alignment.CenterEnd,Modifier.width(48.dp)){
                        change(draft.copy(lifts=draft.lifts.filterNot{it.id==lift.id}))
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    EditorButton("−","$name 减一组",lift.fewerSets()!=lift){change(draft.change(lift.fewerSets()))}
                    Text("${lift.workingTotal} 组",style=Paper.label)
                    EditorButton("＋","$name 加一组",lift.workingTotal<100){
                        change(draft.change(lift.copy(sets=lift.sets+SetLine())))
                    }
                    BasicTextField(lift.goal,{ value->
                        val goal=value.replace('–','-').replace('－','-')
                        if(goal.length<=7 && goal.all{it in '0'..'9' || it=='-'}) change(draft.change(lift.copy(goal=goal)))
                    },Modifier.weight(1f).heightIn(min=48.dp).semantics{contentDescription="$name 目标次数"}
                        .background(Paper.inset,Paper.corner).padding(horizontal=6.dp,vertical=12.dp),
                        singleLine=true,textStyle=Paper.number.copy(fontSize=14.sp,color=Paper.ink),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii),
                        cursorBrush=SolidColor(Paper.positive))
                    Text(" 次",style=Paper.caption,color=Paper.muted)
                    EditorButton("↑","$name 上移",idx>0){change(draft.move(lift.id,-1))}
                    EditorButton("↓","$name 下移",idx<draft.lifts.lastIndex){change(draft.move(lift.id,1))}
                }
                if(!validGoal(lift.goal))Text("请填正整数或从小到大的范围，如 8-12",style=Paper.caption,color=Paper.warning)
                if(lift.written)Text("已填的组会保留，替换或移除后保存时会再次确认",style=Paper.caption,color=Paper.muted)
                Spacer(Modifier.height(8.dp))
                Rule()
            }
        }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        QuietAction("＋ 添加动作",Paper.positive,modifier=Modifier.weight(1f)){pick("")}
        if(canReset)QuietAction("恢复原课表",onClick=reset)
    }
    if(hasTemplate && valid && !reusable) Text("保存课表时，每项需有 1 至 100 个正式组。",style=Paper.caption,color=Paper.warning)
    if(draft.lifts.isEmpty())Text("请先添加动作。",style=Paper.caption,color=Paper.muted)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(editToday)PrimaryAction(if(hasTemplate)"只改今天" else "保存今日",Modifier.weight(1f),enabled=valid){commit(false)}
        if(hasTemplate)PrimaryAction(if(editToday)"也保存到课表" else "保存课表",Modifier.weight(1f),ink=editToday,enabled=reusable){commit(true)}
    }
}

@Composable private fun EditorButton(text:String,desc:String,enabled:Boolean,click:()->Unit){
    Box(Modifier.size(48.dp).semantics{contentDescription=desc}.clickable(enabled=enabled,onClick=click),
        contentAlignment=Alignment.Center){
        Text(text,style=Paper.subtitle,color=if(enabled)Paper.ink else Paper.tick)
    }
}
