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

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import java.math.BigDecimal

@Composable internal fun LiftBlock(e:Exercise,lift:Lift,note:String?,previous:List<SetLine>,
    change:((Lift)->Lift)->Unit,view:(Boolean)->Unit,replace:()->Unit,delete:()->Unit,removeSet:(Int)->Unit,
    onSetChecked:()->Unit={}){
    var expanded by rememberSaveable(lift.id,lift.fig){mutableStateOf(true)}
    var message by remember(lift.fig){mutableStateOf("")}
    var menuOpen by remember{mutableStateOf(false)}
    var activeSetIdx by remember(lift.id){mutableIntStateOf(-1)}
    val coach=LocalCoach.current
    val haptic=LocalHapticFeedback.current
    val focus=LocalFocusManager.current
    val allDone=lift.sets.isNotEmpty() && lift.completed==lift.sets.size
    val liftVolume=lift.sets.sumOf(SetLine::grams)
    var wasAllDone by remember(lift.id){mutableStateOf(allDone)}
    LaunchedEffect(allDone){
        if(allDone && !wasAllDone){
            delay(900L)
            expanded=false
        }
        wasAllDone=allDone
    }

    if(!expanded){
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp).clickable{expanded=true}.padding(vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically){
            Text(e.zh,style=Paper.title,modifier=Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis)
            if(allDone){
                Spacer(Modifier.width(7.dp))
                Canvas(Modifier.size(14.dp)){
                    val sw=2.dp.toPx()
                    drawLine(Paper.positive,Offset(size.width*.12f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                    drawLine(Paper.positive,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                }
            }
            Spacer(Modifier.weight(1f))
            val summary=buildString {
                append("${lift.completed}/${lift.sets.size}")
                if(liftVolume>0L) append(" · ${kgText(liftVolume)} kg")
            }
            Text(summary+" ›",style=Paper.micro,color=if(allDone)Paper.positive else Paper.muted)
        }
        Rule(true)
        return
    }

    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f).clickable{expanded=false}.heightIn(min=48.dp),
            verticalArrangement=Arrangement.Center){
            Text(e.zh,style=Paper.title,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text("${lift.completed}/${lift.sets.size} · ${lift.goal}",
                style=Paper.micro,color=if(allDone)Paper.positive else Paper.muted,
                modifier=Modifier.padding(top=2.dp))
        }
        Spacer(Modifier.width(8.dp))
        OutlineAction("3D",minWidth=42.dp){view(false)}
        Spacer(Modifier.width(6.dp))
        AiBadge("纠偏",outlined=true,minWidth=56.dp){coach(e.fig)}
        Box(Modifier.size(width=36.dp,height=48.dp).clickable{menuOpen=true}
            .semantics{contentDescription="更多操作"},contentAlignment=Alignment.CenterEnd){
            Canvas(Modifier.size(width=16.dp,height=4.dp)){
                for(cx in listOf(size.width*.15f,size.width*.5f,size.width*.85f))
                    drawCircle(Paper.muted,1.8.dp.toPx(),Offset(cx,center.y))
            }
            DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false},containerColor=Paper.elevated){
                DropdownMenuItem(text={Text("替换动作",style=Paper.label,color=Paper.ink)},
                    onClick={menuOpen=false;replace()})
                DropdownMenuItem(text={Text("收起",style=Paper.label,color=Paper.ink)},
                    onClick={menuOpen=false;expanded=false})
                DropdownMenuItem(text={Text("移除动作",style=Paper.label,color=Paper.warning)},
                    onClick={menuOpen=false;delete()})
            }
        }
    }
    Row(Modifier.fillMaxWidth().clickable{view(false)}.padding(top=2.dp,bottom=10.dp),
        verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.width(2.dp).height(16.dp).background(if(note.isNullOrBlank())Paper.strong else Paper.brass))
        Spacer(Modifier.width(8.dp))
        Text(if(note.isNullOrBlank())e.reminder else note,
            style=Paper.caption.copy(fontSize=13.sp,lineHeight=18.sp),
            color=if(note.isNullOrBlank())Paper.muted else Paper.ink,maxLines=2,overflow=TextOverflow.Ellipsis)
    }
    Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
        lift.sets.forEachIndexed { i,s->
            val prior=previous.getOrNull(i)?:lift.sets.take(i).lastOrNull{it.done}?:previous.lastOrNull()
            val hint=prior?:SetLine(if(e.equipment=="自重")"0" else "","")
            fun modify(f:(SetLine)->SetLine){
                message=""
                change{l->l.copy(sets=l.sets.mapIndexed{j,old->if(i==j)f(old) else old})}
            }
            fun stepKg(delta:BigDecimal){
                modify { cur->
                    val base=cur.kg.ifEmpty{hint.kg}.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val next=(base+delta).max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                    val updated=cur.copy(kg=next)
                    updated.copy(done=cur.done && updated.valid)
                }
            }
            fun stepReps(delta:Int){
                modify { cur->
                    val base=cur.reps.ifEmpty{hint.reps}.toIntOrNull() ?: 0
                    val next=(base+delta).coerceAtLeast(1).toString()
                    val updated=cur.copy(reps=next)
                    updated.copy(done=cur.done && updated.valid)
                }
            }
            Column(Modifier.fillMaxWidth().background(if(s.done)Paper.tint else Color.Transparent,Paper.corner)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.width(24.dp).height(48.dp).clickable{
                        activeSetIdx=if(activeSetIdx==i)-1 else i
                    },contentAlignment=Alignment.CenterStart){
                        Text("${i+1}",style=Paper.micro.copy(fontSize=12.sp),
                            color=if(s.done)Paper.positive else if(activeSetIdx==i)Paper.ink else Paper.muted)
                    }
                    NumberBox(s.kg,hint.kg,"kg","重量",i,true,s.done){v->
                        modify{ cur->
                            val updated=cur.copy(kg=v)
                            updated.copy(done=cur.done && updated.valid)
                        }
                    }
                    Text("×",style=Paper.micro,color=Paper.muted,modifier=Modifier.padding(horizontal=6.dp))
                    NumberBox(s.reps,hint.reps,"次","次数",i,false,s.done){v->
                        modify{ cur->
                            val updated=cur.copy(reps=v)
                            updated.copy(done=cur.done && updated.valid)
                        }
                    }
                    Box(Modifier.width(44.dp).height(48.dp).semantics{
                        contentDescription="第${i+1}组完成";role=Role.Checkbox
                        toggleableState=androidx.compose.ui.state.ToggleableState(s.done)
                    }.clickable{
                        val next=s.toggle(hint)
                        if(s==next)message="请填写重量和次数，自重可填 0"
                        else {
                            focus.clearFocus()
                            val checking=!s.done
                            modify{it.toggle(hint)}
                            if(checking){
                                activeSetIdx=-1
                                onSetChecked()
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },contentAlignment=Alignment.CenterEnd){
                        Canvas(Modifier.size(24.dp).background(if(s.done)Paper.positive else Paper.elevated,Paper.corner)
                            .border(1.dp,if(s.done)Paper.positive else Paper.strong,Paper.corner)){
                            if(s.done){
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.2f,size.height*.51f),Offset(size.width*.44f,size.height*.74f),2.dp.toPx())
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.44f,size.height*.74f),Offset(size.width*.81f,size.height*.26f),2.dp.toPx())
                            }
                        }
                    }
                }
                if(activeSetIdx==i){
                    Row(Modifier.fillMaxWidth().padding(start=24.dp,bottom=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
                        listOf("−2.5" to {stepKg(BigDecimal("-2.5"))},"+2.5" to {stepKg(BigDecimal("2.5"))},
                            "−1次" to {stepReps(-1)},"+1次" to {stepReps(1)}).forEach { (label,act)->
                            Box(Modifier.weight(1f).height(32.dp).background(Paper.elevated,Paper.corner)
                                .border(1.dp,Paper.rule,Paper.corner).clickable(onClick=act),
                                contentAlignment=Alignment.Center){
                                Text(label,style=Paper.micro,color=Paper.ink)
                            }
                        }
                    }
                }
            }
        }
    }
    if(message.isNotEmpty())Text(message,style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(top=6.dp))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        QuietAction("＋ 加一组",color=Paper.ink){change{it.copy(sets=it.sets+SetLine())}}
        Spacer(Modifier.weight(1f))
        if(lift.sets.size>1)QuietAction("删末组",color=Paper.muted,align=Alignment.CenterEnd){removeSet(lift.sets.lastIndex)}
    }
    Rule(true)
}
@Composable private fun RowScope.NumberBox(value:String,hint:String,unit:String,label:String,index:Int,
    weight:Boolean,done:Boolean,edit:(String)->Unit){
    val focus=LocalFocusManager.current
    BasicTextField(value,{raw->
        val s=raw.replace(',','.')
        if(if(weight)s.matches(Regex("[0-9]{0,4}(\\.[0-9]{0,3})?")) else s.matches(Regex("[0-9]{0,4}"))) edit(s)
    },singleLine=true,modifier=Modifier.weight(1f).heightIn(min=48.dp).semantics{contentDescription="第${index+1}组$label"},
        textStyle=Paper.number.copy(fontSize=16.sp,color=if(done)Paper.positive else Paper.ink,textAlign=TextAlign.Center),
        keyboardOptions=KeyboardOptions(keyboardType=if(weight)KeyboardType.Decimal else KeyboardType.Number,
            imeAction=if(weight)ImeAction.Next else ImeAction.Done),
        keyboardActions=KeyboardActions(onNext={focus.moveFocus(FocusDirection.Next)},onDone={focus.clearFocus()}),
        decorationBox={field->Box(Modifier.fillMaxWidth().height(40.dp)
            .background(if(done)Color.Transparent else Paper.inset,Paper.corner)
            .padding(horizontal=10.dp),contentAlignment=Alignment.Center){
            if(value.isEmpty())Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=15.sp),color=Paper.muted)
            field()
            Text(unit,style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                modifier=Modifier.align(Alignment.CenterEnd))
        }})
}
