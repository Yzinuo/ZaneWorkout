package com.zane.workout.featureworkout

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

internal fun reorderLifts(lifts:List<Lift>, fromIndex:Int, toIndex:Int):List<Lift> {
    if(fromIndex==toIndex || fromIndex !in lifts.indices || toIndex !in lifts.indices) return lifts
    return lifts.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
}

@Composable internal fun ColumnScope.PlanEditor(
    draft:Session, exercises:Map<String,Exercise>, editToday:Boolean, canReset:Boolean,
    change:(Session)->Unit, pick:(String)->Unit, reset:()->Unit, commit:(Boolean)->Unit, close:()->Unit
){
    val hasTemplate=draft.template.isNotEmpty()
    val valid=draft.lifts.isNotEmpty() && draft.lifts.all{validGoal(it.goal)}
    val reusable=valid && hasTemplate && draft.lifts.all{it.workingTotal in 1..100}
    val haptic=LocalHapticFeedback.current
    val currentDraft by rememberUpdatedState(draft)
    val onChange by rememberUpdatedState(change)
    val rowStepPx=with(LocalDensity.current){ 96.dp.toPx() }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }

    Row(Modifier.fillMaxWidth().padding(bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
        Text(
            if(editToday)"调整今日计划" else "调整课表 · D${draft.ordinal+1}",
            style=Paper.title,
            modifier=Modifier.weight(1f)
        )
        QuietAction("取消",modifier=Modifier.widthIn(min=48.dp),align=Alignment.CenterEnd,onClick=close)
    }
    LazyColumn(
        Modifier.weight(1f,fill=false).fillMaxWidth(),
        verticalArrangement=Arrangement.spacedBy(10.dp),
        contentPadding=PaddingValues(bottom=8.dp)
    ){
        itemsIndexed(draft.lifts,key={_,lift->lift.id}){idx,lift->
            val name=exercises.getValue(lift.fig).zh
            val isDragging=draggingId==lift.id
            StudioCard(
                modifier=Modifier.fillMaxWidth()
                    .zIndex(if(isDragging) 2f else 0f)
                    .graphicsLayer {
                        translationY=if(isDragging) dragDeltaY else 0f
                        scaleX=if(isDragging) 1.02f else 1f
                        scaleY=if(isDragging) 1.02f else 1f
                    },
                shape=RoundedCornerShape(16.dp),
                containerColor=if(isDragging) Paper.elevated else Paper.canvas,
                contentPadding=PaddingValues(horizontal=14.dp,vertical=12.dp),
                elevation=if(isDragging && !Paper.dark) 12.dp else 0.dp
            ){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Box(
                        Modifier.size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .pointerInput(lift.id){
                                detectDragGestures(
                                    onDragStart={
                                        draggingId=lift.id
                                        dragDeltaY=0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd={ draggingId=null; dragDeltaY=0f },
                                    onDragCancel={ draggingId=null; dragDeltaY=0f },
                                    onDrag={ changeEvent, dragAmount ->
                                        changeEvent.consume()
                                        dragDeltaY+=dragAmount.y
                                        val latest=currentDraft
                                        val curIdx=latest.lifts.indexOfFirst{it.id==lift.id}
                                        if(curIdx>=0){
                                            if(dragDeltaY>rowStepPx*0.55f && curIdx<latest.lifts.lastIndex){
                                                onChange(latest.copy(lifts=reorderLifts(latest.lifts,curIdx,curIdx+1)))
                                                dragDeltaY-=rowStepPx
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if(dragDeltaY<-rowStepPx*0.55f && curIdx>0){
                                                onChange(latest.copy(lifts=reorderLifts(latest.lifts,curIdx,curIdx-1)))
                                                dragDeltaY+=rowStepPx
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }
                                )
                            }
                            .semantics {
                                contentDescription="$name 拖动排序"
                                customActions=buildList {
                                    if(idx>0) add(CustomAccessibilityAction("$name 上移"){
                                        change(draft.copy(lifts=reorderLifts(draft.lifts,idx,idx-1))); true
                                    })
                                    if(idx<draft.lifts.lastIndex) add(CustomAccessibilityAction("$name 下移"){
                                        change(draft.copy(lifts=reorderLifts(draft.lifts,idx,idx+1))); true
                                    })
                                }
                            },
                        contentAlignment=Alignment.Center
                    ){
                        Canvas(Modifier.size(16.dp,12.dp)){
                            val sw=1.7.dp.toPx()
                            val col=if(isDragging) Paper.ink else Paper.tertiary
                            drawLine(col,Offset(0f,size.height*.2f),Offset(size.width,size.height*.2f),sw,StrokeCap.Round)
                            drawLine(col,Offset(0f,size.height*.5f),Offset(size.width,size.height*.5f),sw,StrokeCap.Round)
                            drawLine(col,Offset(0f,size.height*.8f),Offset(size.width,size.height*.8f),sw,StrokeCap.Round)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text(name,style=Paper.subtitle,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                            if(lift.written){
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if(lift.completed>0)"已练 ${lift.completed}组" else "已填",
                                    style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.SemiBold),
                                    color=Paper.positive,
                                    modifier=Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=7.dp,vertical=2.dp)
                                )
                            }
                        }
                    }
                    QuietAction("替换",Paper.positive,Alignment.Center,Modifier.width(48.dp)){pick(lift.id)}
                    QuietAction("移除",Paper.warning,Alignment.CenterEnd,Modifier.width(44.dp)){
                        change(draft.copy(lifts=draft.lifts.filterNot{it.id==lift.id}))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    EditorButton("−","$name 减一组",lift.fewerSets()!=lift){change(draft.change(lift.fewerSets()))}
                    Text("${lift.workingTotal} 组",style=Paper.number.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                    EditorButton("＋","$name 加一组",lift.workingTotal<100){
                        change(draft.change(lift.copy(sets=lift.sets+SetLine())))
                    }
                    Spacer(Modifier.width(4.dp))
                    BasicTextField(
                        lift.goal,
                        { value->
                            val goal=value.replace('–','-').replace('－','-')
                            if(goal.length<=7 && goal.all{it in '0'..'9' || it=='-'}) change(draft.change(lift.copy(goal=goal)))
                        },
                        Modifier.weight(1f).heightIn(min=42.dp).semantics{contentDescription="$name 目标次数"}
                            .clip(Paper.corner)
                            .background(Paper.elevated)
                            .padding(horizontal=8.dp,vertical=10.dp),
                        singleLine=true,
                        textStyle=Paper.number.copy(fontSize=14.sp,color=Paper.ink,textAlign=TextAlign.Center),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii),
                        cursorBrush=SolidColor(Paper.positive),
                        decorationBox={ inner->
                            Box(contentAlignment=Alignment.Center){
                                if(lift.goal.isEmpty()) Text("8-12",style=Paper.number.copy(fontSize=13.5.sp),color=Paper.tick)
                                inner()
                            }
                        }
                    )
                    Text("次",style=Paper.caption,color=Paper.muted)
                }
                if(!validGoal(lift.goal)){
                    Text("请填正整数或范围，如 8-12",style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(top=4.dp))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        QuietAction("＋ 添加动作",Paper.positive,modifier=Modifier.weight(1f)){pick("")}
        if(canReset)QuietAction("恢复原课表",onClick=reset)
    }
    if(hasTemplate && valid && !reusable){
        Text("每项需有 1 至 100 个正式组",style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(bottom=6.dp))
    }
    if(draft.lifts.isEmpty()){
        Text("请先添加动作",style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(bottom=6.dp))
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        if(editToday)PrimaryAction(if(hasTemplate)"只改今天" else "保存今日",Modifier.weight(1f),enabled=valid){commit(false)}
        if(hasTemplate)PrimaryAction(if(editToday)"也保存到课表" else "保存课表",Modifier.weight(1f),ink=editToday,enabled=reusable){commit(true)}
    }
}

@Composable private fun EditorButton(text:String,desc:String,enabled:Boolean,click:()->Unit){
    Box(
        Modifier.size(38.dp).clip(CircleShape)
            .background(if(enabled) Paper.elevated else Paper.inset)
            .semantics{contentDescription=desc}
            .clickable(enabled=enabled,onClick=click),
        contentAlignment=Alignment.Center
    ){
        Text(text,style=Paper.subtitle,color=if(enabled) Paper.ink else Paper.tick)
    }
}
