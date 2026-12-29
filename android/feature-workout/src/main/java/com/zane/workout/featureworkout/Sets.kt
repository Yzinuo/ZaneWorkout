package com.zane.workout.featureworkout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import java.math.BigDecimal

internal data class SetEditState(val activeSetIdx:Int=-1, val keyboardField:Int=-1){
    fun onTapSlot(setIndex:Int, field:Int):SetEditState =
        if(activeSetIdx==setIndex) copy(keyboardField=field)
        else SetEditState(activeSetIdx=setIndex, keyboardField=-1)
    fun onTapBadge(setIndex:Int):SetEditState =
        if(activeSetIdx==setIndex) SetEditState()
        else SetEditState(activeSetIdx=setIndex, keyboardField=-1)
    fun onSetChecked():SetEditState = SetEditState()
}

@Composable internal fun LiftFocus(
    e:Exercise,
    lift:Lift,
    note:String?,
    previous:List<SetLine>,
    restElapsed:Int,
    restTargetSec:Int,
    restRunning:Boolean,
    onCycleRestTarget:()->Unit,
    onResetRest:()->Unit,
    onStopRest:()->Unit,
    enableAlerts:(()->Unit)?,
    free:Boolean,
    finished:Boolean,
    onFinish:()->Unit,
    onAddNext:()->Unit,
    onBack:()->Unit,
    change:((Lift)->Lift)->Unit,
    view:(Boolean)->Unit,
    replace:()->Unit,
    delete:()->Unit,
    removeSet:(Int)->Unit,
    onMoveUp:(()->Unit)?=null,
    onMoveDown:(()->Unit)?=null,
    onSetChecked:()->Unit={},
    nextPendingLiftId:String?=null,
    nextPendingLiftName:String?=null,
    onGoNext:(String)->Unit={}
){
    var message by remember(lift.id,lift.fig){mutableStateOf("")}
    var menuOpen by remember{mutableStateOf(false)}
    var editState by remember(lift.id){mutableStateOf(SetEditState())}
    val coach=LocalCoach.current
    val haptic=LocalHapticFeedback.current
    val focus=LocalFocusManager.current
    val allDone=lift.allDone
    val workingTotal=lift.workingTotal
    val liftProgress by animateFloatAsState(
        targetValue=if(workingTotal>0) (lift.completed.toFloat()/workingTotal).coerceIn(0f,1f) else 0f,
        animationSpec=spring(dampingRatio=0.86f,stiffness=380f),
        label="lift_progress"
    )
    val firstPendingIdx=lift.sets.indexOfFirst{!it.done}
    val stepDelta=remember(e.equipment){
        when(e.equipment){
            "哑铃"->BigDecimal("2")
            "固定器械"->BigDecimal("5")
            else->BigDecimal("2.5")
        }
    }
    val stepText=stepDelta.stripTrailingZeros().toPlainString()
    val goalMinReps=remember(lift.goal){lift.goal.substringBefore('-').trim().toIntOrNull() ?: 8}

    fun hintForIndex(i:Int):SetLine {
        val workingOrd=lift.sets.take(i).count{!it.warmup}
        val s=lift.sets[i]
        val earlierDone=if(!s.warmup) lift.sets.take(i).lastOrNull{it.done && !it.warmup} else null
        val prevWorking=if(!s.warmup) previous.getOrNull(workingOrd)?.takeIf{it.done} else null
        val aiTarget=if(!s.warmup && lift.targetKg.isNotBlank()){
            SetLine(lift.targetKg, lift.goal.substringBefore('-').trim().ifBlank{"8"})
        } else null
        val prior=if(s.warmup) null else earlierDone ?: aiTarget ?: prevWorking
        return prior ?: SetLine(if(e.equipment in listOf("自重","单杠"))"0" else "","")
    }

    val pendingWorkingLabel=remember(lift.sets,firstPendingIdx){
        if(firstPendingIdx<0) ""
        else if(lift.sets[firstPendingIdx].warmup) "热身组"
        else "第 ${lift.sets.take(firstPendingIdx).count{!it.warmup}+1} 组"
    }

    val reached=restElapsed>=restTargetSec
    val remaining=(restTargetSec-restElapsed).coerceAtLeast(0)
    val displaySec=if(reached) restElapsed-restTargetSec else remaining
    val timerText="${(displaySec/60).toString().padStart(2,'0')}:${(displaySec%60).toString().padStart(2,'0')}"

    Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()){
        // Top minimal header (timer always anchored top-right)
        Row(
            Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            BackButton(onClick=onBack)
            Column(
                Modifier.weight(1f).padding(horizontal=8.dp),
                horizontalAlignment=Alignment.CenterHorizontally
            ){
                Text(
                    e.zh,
                    style=Paper.title.copy(fontSize=18.sp),
                    color=Paper.ink,
                    maxLines=1,
                    overflow=TextOverflow.Ellipsis
                )
                Text(
                    "${lift.completed}/$workingTotal 组 · 目标 ${lift.goal} 次",
                    style=Paper.caption.copy(fontSize=12.sp),
                    color=if(allDone) Paper.positive else Paper.muted,
                    maxLines=1
                )
            }
            if(restRunning){
                Row(
                    Modifier.heightIn(min=48.dp)
                        .clip(Paper.pill)
                        .background(if(reached) Paper.warnFill else Paper.tint)
                        .clickable(onClick=onCycleRestTarget)
                        .padding(horizontal=11.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if(reached) Paper.brass else Paper.positive))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if(reached) "+$timerText" else timerText,
                        style=Paper.number.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),
                        color=if(reached) Paper.brass else Paper.positive
                    )
                }
            } else if(!allDone){
                Row(
                    Modifier.height(38.dp)
                        .clip(Paper.pill)
                        .background(Paper.inset)
                        .clickable(onClick=onResetRest)
                        .semantics{contentDescription="开始组间休息计时"}
                        .padding(horizontal=10.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Canvas(Modifier.size(13.dp)){
                        val sw=1.5.dp.toPx()
                        drawCircle(Paper.muted,size.width*.38f,center=Offset(center.x,center.y+1.dp.toPx()),style=Stroke(sw))
                        drawLine(Paper.muted,Offset(center.x,center.y+1.dp.toPx()),Offset(center.x,center.y-2.5.dp.toPx()),sw,StrokeCap.Round)
                        drawLine(Paper.muted,Offset(center.x-2.dp.toPx(),1.dp.toPx()),Offset(center.x+2.dp.toPx(),1.dp.toPx()),sw,StrokeCap.Round)
                    }
                    Spacer(Modifier.width(5.dp))
                    Text("${restTargetSec}s",style=Paper.number.copy(fontSize=12.sp),color=Paper.muted)
                }
            }
            Box{
                CircleIconButton("更多操作",containerColor=Paper.inset,onClick={menuOpen=true}){
                    Canvas(Modifier.size(width=16.dp,height=4.dp)){
                        for(cx in listOf(size.width*.15f,size.width*.5f,size.width*.85f))
                            drawCircle(Paper.ink,1.8.dp.toPx(),Offset(cx,center.y))
                    }
                }
                DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false},containerColor=Paper.elevated){
                    DropdownMenuItem(
                        text={Text("替换动作",style=Paper.label,color=Paper.ink)},
                        onClick={menuOpen=false;replace()}
                    )
                    if(onMoveUp!=null){
                        DropdownMenuItem(
                            text={Text("上移",style=Paper.label,color=Paper.ink)},
                            onClick={menuOpen=false;onMoveUp()}
                        )
                    }
                    if(onMoveDown!=null){
                        DropdownMenuItem(
                            text={Text("下移",style=Paper.label,color=Paper.ink)},
                            onClick={menuOpen=false;onMoveDown()}
                        )
                    }
                    if(lift.sets.size>1){
                        DropdownMenuItem(
                            text={Text("删末组",style=Paper.label,color=Paper.muted)},
                            onClick={menuOpen=false;removeSet(lift.sets.lastIndex)}
                        )
                    }
                    DropdownMenuItem(
                        text={Text("移除动作",style=Paper.label,color=Paper.warning)},
                        onClick={menuOpen=false;delete()}
                    )
                }
            }
        }

        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal=Paper.gutter,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)
        ){
            // Exercise-scoped quick links (+ active rest alert opt-in when resting)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                Chip("3D 解剖",textColor=Paper.ink){view(false)}
                AiBadge("AI 纠偏",outlined=true){coach(e.fig)}
                if(restRunning){
                    Chip("结束休息",textColor=Paper.muted,onClick=onStopRest)
                }
                if(enableAlerts!=null && restRunning){
                    Chip("开启休息通知",textColor=Paper.positive,onClick=enableAlerts)
                }
            }

            // AI plan recommendation banner (if applied from AI plan)
            if(lift.targetNote.isNotBlank() || lift.targetKg.isNotBlank()){
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Paper.tint)
                        .padding(horizontal=14.dp,vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Paper.chartLine))
                    Spacer(Modifier.width(9.dp))
                    Text(
                        lift.targetNote.ifBlank{"推荐 ${lift.targetKg} kg"},
                        style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),
                        color=Paper.positive,
                        maxLines=2,
                        overflow=TextOverflow.Ellipsis,
                        modifier=Modifier.weight(1f)
                    )
                }
            }

            // Personal cue / reminder soft pill box
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Paper.inset)
                    .padding(horizontal=14.dp,vertical=11.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                Box(
                    Modifier.size(7.dp).clip(CircleShape)
                        .background(if(note.isNullOrBlank()) Paper.positive else Paper.brass)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if(note.isNullOrBlank()) e.reminder else note,
                    style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),
                    color=if(note.isNullOrBlank()) Paper.muted else Paper.ink,
                    maxLines=2,
                    overflow=TextOverflow.Ellipsis,
                    modifier=Modifier.weight(1f)
                )
            }

            // Pure-white multi-set floating card
            StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=12.dp,vertical=14.dp)){
                Box(
                    Modifier.fillMaxWidth().padding(horizontal=4.dp).padding(bottom=12.dp)
                        .height(4.dp).clip(Paper.pill).background(Paper.inset)
                ){
                    Box(
                        Modifier.fillMaxWidth(liftProgress).fillMaxHeight()
                            .clip(Paper.pill)
                            .background(if(allDone) Paper.positive else Paper.chartLine)
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom=8.dp,start=4.dp,end=4.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Text("组",style=Paper.eyebrow,color=Paper.tertiary,textAlign=TextAlign.Center,modifier=Modifier.width(38.dp))
                    Text("上次",style=Paper.eyebrow,color=Paper.tertiary,textAlign=TextAlign.Center,modifier=Modifier.width(54.dp))
                    Text("kg",style=Paper.eyebrow,color=Paper.tertiary,textAlign=TextAlign.Center,modifier=Modifier.weight(1f))
                    Spacer(Modifier.width(16.dp))
                    Text("次",style=Paper.eyebrow,color=Paper.tertiary,textAlign=TextAlign.Center,modifier=Modifier.weight(0.84f))
                    Text("✓",style=Paper.eyebrow,color=Paper.tertiary,textAlign=TextAlign.Center,modifier=Modifier.width(48.dp))
                }

                Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                    var workingOrd=0
                    lift.sets.forEachIndexed { i,s->
                        val ord=if(s.warmup) -1 else workingOrd++
                        val prevWorking=if(ord>=0) previous.getOrNull(ord)?.takeIf{it.done} else null
                        val hint=hintForIndex(i)
                        val isPr=s.done && !s.warmup && prevWorking!=null && s.kg.toBigDecimal().compareTo(prevWorking.kg.toBigDecimal())==0 && s.reps.toInt()>prevWorking.reps.toInt()
                        val isCurrentSet=!allDone && i==firstPendingIdx
                        val isRowActive=editState.activeSetIdx==i
                        val isTyping=isRowActive && editState.keyboardField!=-1
                        val targetBg=when{
                            s.done && s.warmup -> Paper.inset
                            s.done -> Paper.tint
                            isRowActive -> Paper.canvas
                            isCurrentSet -> Paper.canvas.copy(alpha=0.65f)
                            else -> Color.Transparent
                        }
                        val rowBg by animateColorAsState(targetBg, spring(stiffness=Spring.StiffnessMedium), label="row_bg_$i")
                        val checkScale by animateFloatAsState(
                            targetValue=if(s.done) 1.04f else 1f,
                            animationSpec=spring(dampingRatio=0.45f,stiffness=520f),
                            label="check_scale_$i"
                        )

                        fun modify(f:(SetLine)->SetLine){
                            message=""
                            change{l->l.copy(sets=l.sets.mapIndexed{j,old->if(i==j)f(old) else old})}
                        }
                        fun stepKg(delta:BigDecimal){
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            modify { cur->
                                val base=cur.kg.ifEmpty{hint.kg}.toBigDecimalOrNull() ?: BigDecimal.ZERO
                                val next=(base+delta).max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                                val updated=cur.copy(kg=next)
                                updated.copy(done=cur.done && updated.valid)
                            }
                        }
                        fun stepReps(delta:Int){
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            modify { cur->
                                val rawBase=cur.reps.ifEmpty{hint.reps}.toIntOrNull()
                                val next=if(rawBase==null && s.warmup)1
                                    else if(rawBase==null && delta>0) goalMinReps
                                    else ((rawBase ?: goalMinReps)+delta).coerceAtLeast(1)
                                val updated=cur.copy(reps=next.toString())
                                updated.copy(done=cur.done && updated.valid)
                            }
                        }

                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(rowBg)
                                .padding(horizontal=4.dp,vertical=4.dp)
                        ){
                            Row(
                                Modifier.fillMaxWidth().heightIn(min=52.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Box(
                                    Modifier.width(38.dp).heightIn(min=48.dp)
                                        .semantics{contentDescription="第${i+1}组设置"}
                                        .clickable{
                                            focus.clearFocus()
                                            editState=editState.onTapBadge(i)
                                        },
                                    contentAlignment=Alignment.Center
                                ){
                                    Box(
                                        Modifier.size(28.dp).clip(CircleShape)
                                            .background(when{
                                                isRowActive -> Paper.action
                                                s.warmup -> Paper.brass.copy(alpha=0.14f)
                                                isCurrentSet -> Paper.elevated
                                                else -> Paper.inset
                                            }),
                                        contentAlignment=Alignment.Center
                                    ){
                                        Text(
                                            if(s.warmup)"W" else "${ord+1}",
                                            style=Paper.micro.copy(fontSize=11.5.sp,fontWeight=FontWeight.SemiBold),
                                            color=when{
                                                isRowActive -> Paper.onAction
                                                s.warmup -> Paper.brass
                                                s.done -> Paper.positive
                                                else -> Paper.ink
                                            }
                                        )
                                    }
                                }
                                Box(Modifier.width(54.dp).padding(horizontal=2.dp),contentAlignment=Alignment.Center){
                                    val prevText=when{
                                        s.warmup -> "热身"
                                        prevWorking!=null && prevWorking.kg.isNotEmpty() && prevWorking.reps.isNotEmpty() ->
                                            "${prevWorking.kg}×${prevWorking.reps}"
                                        else -> "—"
                                    }
                                    Text(
                                        prevText,
                                        style=Paper.number.copy(fontSize=11.sp),
                                        color=if(isPr) Paper.brass else Paper.tertiary,
                                        maxLines=1,
                                        overflow=TextOverflow.Clip
                                    )
                                }
                                if(isTyping){
                                    ActiveNumberBox(
                                        value=s.kg,hint=hint.kg,label="重量",index=i,weight=true,done=s.done,
                                        warmup=s.warmup,autoFocus=editState.keyboardField==0,
                                        onFocus={editState=SetEditState(i,0)},onNext={editState=SetEditState(i,1)}
                                    ){v->
                                        modify{cur->
                                            val updated=cur.copy(kg=v)
                                            updated.copy(done=cur.done && updated.valid)
                                        }
                                    }
                                    Text("×",style=Paper.micro,color=Paper.muted,modifier=Modifier.width(16.dp),textAlign=TextAlign.Center)
                                    ActiveNumberBox(
                                        value=s.reps,hint=hint.reps,label="次数",index=i,weight=false,done=s.done,
                                        warmup=s.warmup,weightFrac=0.84f,autoFocus=editState.keyboardField==1,
                                        onFocus={editState=SetEditState(i,1)},onNext={focus.clearFocus();editState=SetEditState(i,-1)}
                                    ){v->
                                        modify{cur->
                                            val updated=cur.copy(reps=v)
                                            updated.copy(done=cur.done && updated.valid)
                                        }
                                    }
                                } else {
                                    LightNumberSlot(
                                        value=s.kg,hint=hint.kg,label="重量",index=i,done=s.done,
                                        warmup=s.warmup,selectedRow=isRowActive
                                    ){
                                        focus.clearFocus()
                                        editState=editState.onTapSlot(i,0)
                                    }
                                    Text("×",style=Paper.micro,color=Paper.muted,modifier=Modifier.width(16.dp),textAlign=TextAlign.Center)
                                    LightNumberSlot(
                                        value=s.reps,hint=hint.reps,label="次数",index=i,done=s.done,
                                        warmup=s.warmup,weightFrac=0.84f,selectedRow=isRowActive
                                    ){
                                        focus.clearFocus()
                                        editState=editState.onTapSlot(i,1)
                                    }
                                }
                                Box(
                                    Modifier.width(48.dp).heightIn(min=48.dp)
                                        .semantics{
                                            contentDescription="第${i+1}组完成"
                                            role=Role.Checkbox
                                            toggleableState=androidx.compose.ui.state.ToggleableState(s.done)
                                        }
                                        .clickable{
                                            val next=s.toggle(hint)
                                            if(s==next){
                                                message=if(s.reps.toIntOrNull()==0)"次数须大于 0" else "请填写重量和次数，自重可填 0"
                                                editState=SetEditState(i,0)
                                            } else {
                                                focus.clearFocus()
                                                val checking=!s.done
                                                modify{it.toggle(hint)}
                                                if(checking){
                                                    editState=editState.onSetChecked()
                                                    if(!s.warmup) onSetChecked()
                                                }
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                    contentAlignment=Alignment.Center
                                ){
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        if(isPr){
                                            Text("↑",style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.Bold),
                                                color=Paper.brass,modifier=Modifier.padding(end=1.dp))
                                        }
                                        val fillCol by animateColorAsState(
                                            targetValue=if(s.done) (if(s.warmup) Paper.brass else Paper.positive) else Color.Transparent,
                                            animationSpec=spring(stiffness=Spring.StiffnessMedium),
                                            label="check_fill_$i"
                                        )
                                        Box(
                                            Modifier.size(28.dp)
                                                .graphicsLayer{scaleX=checkScale;scaleY=checkScale}
                                                .clip(CircleShape)
                                                .background(fillCol)
                                                .border(
                                                    width=if(s.done) 0.dp else 1.6.dp,
                                                    color=when{
                                                        s.done -> Color.Transparent
                                                        isCurrentSet -> Paper.ink
                                                        else -> Paper.strong
                                                    },
                                                    shape=CircleShape
                                                ),
                                            contentAlignment=Alignment.Center
                                        ){
                                            if(s.done){
                                                Canvas(Modifier.size(12.dp)){
                                                    val sw=2.1.dp.toPx()
                                                    drawLine(Color.White,Offset(size.width*.14f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                                                    drawLine(Color.White,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            AnimatedVisibility(
                                visible=isRowActive,
                                enter=expandVertically(spring(dampingRatio=0.86f,stiffness=480f))+fadeIn(),
                                exit=shrinkVertically(spring(stiffness=520f))+fadeOut()
                            ){
                                // Columns strictly align under 组 | 上次 | kg | × | 次 | ✓
                                Row(
                                    Modifier.fillMaxWidth().padding(top=4.dp,bottom=4.dp),
                                    verticalAlignment=Alignment.CenterVertically
                                ){
                                    Box(Modifier.width(38.dp),contentAlignment=Alignment.Center){
                                        Box(
                                            Modifier.size(width=32.dp,height=34.dp).clip(Paper.pill)
                                                .semantics{contentDescription=if(s.warmup)"改为正式组" else "改为热身组"}
                                                .background(if(s.warmup) Paper.brass else Paper.inset)
                                                .clickable{modify{cur->cur.copy(warmup=!cur.warmup)}},
                                            contentAlignment=Alignment.Center
                                        ){
                                            Text("W",style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),
                                                color=if(s.warmup) Color.White else Paper.ink)
                                        }
                                    }
                                    Box(Modifier.width(54.dp),contentAlignment=Alignment.Center){
                                        if(lift.sets.size>1){
                                            Box(
                                                Modifier.height(34.dp).clip(Paper.pill)
                                                    .background(Paper.warnFill)
                                                    .clickable{editState=SetEditState();removeSet(i)}
                                                    .padding(horizontal=10.dp),
                                                contentAlignment=Alignment.Center
                                            ){
                                                Text("删",style=Paper.caption.copy(fontSize=12.sp,fontWeight=FontWeight.SemiBold),color=Paper.warning)
                                            }
                                        }
                                    }
                                    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                        listOf("−$stepText" to {stepKg(stepDelta.negate())},"+$stepText" to {stepKg(stepDelta)}).forEach{(label,act)->
                                            Box(
                                                Modifier.weight(1f).height(34.dp).clip(Paper.pill)
                                                    .background(Paper.elevated).clickable(onClick=act),
                                                contentAlignment=Alignment.Center
                                            ){
                                                Text(label,style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink,maxLines=1)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Row(Modifier.weight(0.84f),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                        listOf("−1" to {stepReps(-1)},"+1" to {stepReps(1)}).forEach{(label,act)->
                                            Box(
                                                Modifier.weight(1f).height(34.dp).clip(Paper.pill)
                                                    .background(Paper.elevated).clickable(onClick=act),
                                                contentAlignment=Alignment.Center
                                            ){
                                                Text(label,style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink,maxLines=1)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(44.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if(!free || !allDone){
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal=6.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.SpaceEvenly
                    ){
                        QuietAction("＋ 热身组",color=Paper.brass,align=Alignment.Center,modifier=Modifier.weight(1f)){
                            change{it.insertWarmup()}
                        }
                        VerticalRule(16.dp)
                        QuietAction("＋ 添加一组",color=Paper.ink,align=Alignment.Center,modifier=Modifier.weight(1f)){
                            change{it.copy(sets=it.sets+SetLine())}
                        }
                        if(free && !finished && lift.completed>0 && lift.trimEmptyTail().allDone){
                            VerticalRule(16.dp)
                            QuietAction("结束本动作",color=Paper.ink,align=Alignment.Center,modifier=Modifier.weight(1f)){
                                focus.clearFocus()
                                change{it.trimEmptyTail()}
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Bottom full-pill primary CTA (+ pinned validation banner so keyboard never clips it)
        Column(
            Modifier.fillMaxWidth()
                .background(Paper.canvas)
                .padding(horizontal=Paper.gutter,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)
        ){
            if(message.isNotEmpty()){
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Paper.warnFill)
                        .padding(horizontal=12.dp,vertical=9.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.warning))
                    Spacer(Modifier.width(8.dp))
                    Text(message,style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.warning)
                }
            }
            when{
                free && allDone -> {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        QuietAction("再来一组",color=Paper.ink){change{it.copy(sets=it.sets+SetLine())}}
                        if(!finished)QuietAction("结束训练",color=Paper.ink,onClick=onFinish)
                    }
                    if(finished)PrimaryAction("返回今日训练",Modifier.fillMaxWidth(),onClick=onBack)
                    else PrimaryAction("添加下个动作",Modifier.fillMaxWidth(),onClick=onAddNext)
                }
                firstPendingIdx>=0 -> {
                    val s=lift.sets[firstPendingIdx]
                    val hint=hintForIndex(firstPendingIdx)
                    PrimaryAction("完成$pendingWorkingLabel",Modifier.fillMaxWidth()){
                        val next=s.toggle(hint)
                        if(s==next){
                            message=if(s.reps.toIntOrNull()==0)"次数须大于 0" else "请先填好重量和次数，自重可填 0"
                            editState=SetEditState(firstPendingIdx,0)
                        } else {
                            focus.clearFocus()
                            message=""
                            change{l->l.copy(sets=l.sets.mapIndexed{j,old->if(j==firstPendingIdx) next else old})}
                            editState=editState.onSetChecked()
                            if(!s.warmup) onSetChecked()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
                nextPendingLiftId!=null && nextPendingLiftName!=null -> {
                    PrimaryAction("下一动作 · $nextPendingLiftName ›",Modifier.fillMaxWidth()){
                        onGoNext(nextPendingLiftId)
                    }
                }
                else -> {
                    PrimaryAction("返回今日训练",Modifier.fillMaxWidth(),onClick=onBack)
                }
            }
        }
    }
}

@Composable private fun RowScope.LightNumberSlot(
    value:String,
    hint:String,
    label:String,
    index:Int,
    done:Boolean,
    warmup:Boolean=false,
    weightFrac:Float=1f,
    selectedRow:Boolean=false,
    onTap:()->Unit
){
    val doneColor=if(warmup) Paper.brass else Paper.positive
    Box(
        Modifier.weight(weightFrac).heightIn(min=48.dp)
            .clickable(onClick=onTap)
            .semantics{contentDescription="第${index+1}组$label"},
        contentAlignment=Alignment.Center
    ){
        Box(
            Modifier.fillMaxWidth().height(42.dp)
                .clip(Paper.corner)
                .background(if(selectedRow) Paper.elevated else if(done) Color.Transparent else Paper.inset)
                .border(
                    width=if(selectedRow) 1.dp else 0.dp,
                    color=if(selectedRow) Paper.strong else Color.Transparent,
                    shape=Paper.corner
                )
                .padding(horizontal=6.dp),
            contentAlignment=Alignment.Center
        ){
            if(value.isEmpty()){
                Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=15.sp),color=Paper.muted.copy(alpha=0.65f),maxLines=1)
            } else {
                Text(
                    value,
                    style=Paper.number.copy(
                        fontSize=16.sp,
                        fontWeight=if(done) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign=TextAlign.Center
                    ),
                    color=if(done) doneColor else Paper.ink,
                    maxLines=1
                )
            }
        }
    }
}

@Composable private fun RowScope.ActiveNumberBox(
    value:String,
    hint:String,
    label:String,
    index:Int,
    weight:Boolean,
    done:Boolean,
    warmup:Boolean=false,
    weightFrac:Float=1f,
    autoFocus:Boolean=false,
    onFocus:()->Unit,
    onNext:()->Unit,
    edit:(String)->Unit
){
    val requester=remember{FocusRequester()}
    var focused by remember{mutableStateOf(false)}
    val doneColor=if(warmup) Paper.brass else Paper.positive
    LaunchedEffect(autoFocus){
        if(autoFocus) runCatching { requester.requestFocus() }
    }
    BasicTextField(
        value=value,
        onValueChange={raw->
            val s=raw.replace(',','.')
            if(if(weight)s.matches(Regex("[0-9]{0,4}(\\.[0-9]{0,3})?")) else s.matches(Regex("[0-9]{0,4}"))) edit(s)
        },
        singleLine=true,
        cursorBrush=SolidColor(Paper.action),
        modifier=Modifier.weight(weightFrac).heightIn(min=48.dp)
            .focusRequester(requester)
            .onFocusChanged{focused=it.isFocused;if(it.isFocused)onFocus()}
            .semantics{contentDescription="第${index+1}组$label"},
        textStyle=Paper.number.copy(
            fontSize=16.sp,
            fontWeight=FontWeight.SemiBold,
            color=if(done) doneColor else Paper.ink,
            textAlign=TextAlign.Center
        ),
        keyboardOptions=KeyboardOptions(
            keyboardType=if(weight) KeyboardType.Decimal else KeyboardType.Number,
            imeAction=if(weight) ImeAction.Next else ImeAction.Done
        ),
        keyboardActions=KeyboardActions(onNext={onNext()},onDone={onNext()}),
        decorationBox={field->
            Box(
                Modifier.fillMaxWidth().height(42.dp)
                    .clip(Paper.corner)
                    .background(if(focused) Paper.elevated else Paper.inset)
                    .border(
                        width=if(focused) 1.5.dp else 0.dp,
                        color=if(focused) Paper.ink else Color.Transparent,
                        shape=Paper.corner
                    )
                    .padding(horizontal=6.dp),
                contentAlignment=Alignment.Center
            ){
                if(value.isEmpty() && !focused) Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=15.sp),color=Paper.muted.copy(alpha=0.65f))
                field()
            }
        }
    )
}
