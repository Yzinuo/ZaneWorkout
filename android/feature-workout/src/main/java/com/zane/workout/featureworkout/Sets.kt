package com.zane.workout.featureworkout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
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

@Composable internal fun LiftBlock(
    e:Exercise,
    lift:Lift,
    note:String?,
    previous:List<SetLine>,
    isSpotlightLift:Boolean=false,
    collapseSignal:Boolean=false,
    change:((Lift)->Lift)->Unit,
    view:(Boolean)->Unit,
    replace:()->Unit,
    delete:()->Unit,
    removeSet:(Int)->Unit,
    onMoveUp:(()->Unit)?=null,
    onMoveDown:(()->Unit)?=null,
    onSetChecked:()->Unit={}
){
    var expanded by rememberSaveable(lift.id,lift.fig){mutableStateOf(true)}
    var message by remember(lift.fig){mutableStateOf("")}
    var menuOpen by remember{mutableStateOf(false)}
    var activeSetIdx by remember(lift.id){mutableIntStateOf(-1)}
    val coach=LocalCoach.current
    val haptic=LocalHapticFeedback.current
    val focus=LocalFocusManager.current
    val plateRes=LocalPlate.current(e.fig)
    val allDone=lift.sets.isNotEmpty() && lift.completed==lift.sets.size
    val liftVolume=lift.sets.sumOf(SetLine::grams)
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
    val prevSummary=remember(previous){
        val best=previous.maxByOrNull{it.grams} ?: previous.firstOrNull()
        if(best!=null && best.kg.isNotEmpty() && best.reps.isNotEmpty()) "${best.kg}×${best.reps}" else ""
    }

    LaunchedEffect(collapseSignal,allDone){
        if(collapseSignal && allDone) expanded=false
    }

    Column(Modifier.fillMaxWidth()){
        if(!expanded){
            Row(Modifier.fillMaxWidth().heightIn(min=58.dp)
                .background(if(allDone)Paper.tint.copy(alpha=0.72f) else Color.Transparent)
                .clickable{expanded=true}
                .padding(end=4.dp),
                verticalAlignment=Alignment.CenterVertically){
                if(allDone)Box(Modifier.width(2.5.dp).height(58.dp).background(Paper.positive))
                Spacer(Modifier.width(if(allDone)10.dp else 0.dp))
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
                    append("${lift.completed}/${lift.sets.size} 组")
                    if(liftVolume>0L) append(" · ${kgText(liftVolume)} kg")
                }
                Text(summary+"  ▾",style=Paper.micro,color=if(allDone)Paper.positive else Paper.muted)
            }
            Rule(true)
            return@Column
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            if(isSpotlightLift && !allDone){
                Box(Modifier.width(2.5.dp).height(44.dp).background(Paper.prime))
                Spacer(Modifier.width(8.dp))
            } else if(allDone){
                Box(Modifier.width(2.5.dp).height(44.dp).background(Paper.positive))
                Spacer(Modifier.width(8.dp))
            }
            if(plateRes!=0){
                val darkDim=remember{
                    ColorFilter.colorMatrix(ColorMatrix().apply{
                        setToScale(0.76f,0.73f,0.70f,1f)
                    })
                }
                Box(Modifier.size(48.dp).clip(Paper.corner)
                    .clickable{view(false)}
                    .semantics{contentDescription="查看3D解剖"},
                    contentAlignment=Alignment.Center){
                    Image(painterResource(plateRes),null,Modifier.fillMaxSize(),
                        contentScale=ContentScale.Fit,
                        colorFilter=if(Paper.dark)darkDim else null)
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f).clickable{expanded=false}.heightIn(min=48.dp),
                verticalArrangement=Arrangement.Center){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(e.zh,style=Paper.title,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                    Spacer(Modifier.width(6.dp))
                    Text("▴",style=Paper.label.copy(fontSize=13.sp),color=Paper.muted)
                }
                val meta=buildString {
                    append("${lift.completed}/${lift.sets.size} 组 · ${lift.goal} 次")
                    if(prevSummary.isNotEmpty()) append(" · 上次 $prevSummary")
                }
                Text(meta,style=Paper.micro,color=if(allDone)Paper.positive else Paper.muted,
                    maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=2.dp))
            }
            if(plateRes==0){
                Spacer(Modifier.width(6.dp))
                OutlineAction("3D",minWidth=42.dp){view(false)}
            }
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
                    if(onMoveUp!=null){
                        DropdownMenuItem(text={Text("上移",style=Paper.label,color=Paper.ink)},
                            onClick={menuOpen=false;onMoveUp()})
                    }
                    if(onMoveDown!=null){
                        DropdownMenuItem(text={Text("下移",style=Paper.label,color=Paper.ink)},
                            onClick={menuOpen=false;onMoveDown()})
                    }
                    if(lift.sets.size>1){
                        DropdownMenuItem(text={Text("删末组",style=Paper.label,color=Paper.muted)},
                            onClick={menuOpen=false;removeSet(lift.sets.lastIndex)})
                    }
                    DropdownMenuItem(text={Text("收起",style=Paper.label,color=Paper.ink)},
                        onClick={menuOpen=false;expanded=false})
                    DropdownMenuItem(text={Text("移除动作",style=Paper.label,color=Paper.warning)},
                        onClick={menuOpen=false;delete()})
                }
            }
        }
        AnimatedVisibility(
            visible=expanded,
            enter=expandVertically()+fadeIn(),
            exit=shrinkVertically()+fadeOut()
        ){
            Column(Modifier.fillMaxWidth()){
                Row(Modifier.fillMaxWidth().padding(top=2.dp,bottom=6.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.width(2.dp).height(14.dp).background(if(note.isNullOrBlank())Paper.strong else Paper.brass))
                    Spacer(Modifier.width(8.dp))
                    Text(if(note.isNullOrBlank())e.reminder else note,
                        style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=17.sp),
                        color=if(note.isNullOrBlank())Paper.muted else Paper.ink,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                // Ultra-light single column header replacing 24x repeated cell units
                Row(Modifier.fillMaxWidth().padding(bottom=2.dp),verticalAlignment=Alignment.CenterVertically){
                    Spacer(Modifier.width(34.dp))
                    Text("kg",style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                        textAlign=TextAlign.Center,modifier=Modifier.weight(1f))
                    Spacer(Modifier.width(20.dp))
                    Text("次",style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                        textAlign=TextAlign.Center,modifier=Modifier.weight(1f))
                    Spacer(Modifier.width(48.dp))
                }
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    lift.sets.forEachIndexed { i,s->
                        val prior=previous.getOrNull(i)?:lift.sets.take(i).lastOrNull{it.done}?:previous.lastOrNull()
                        val hint=prior?:SetLine(if(e.equipment in listOf("自重","单杠"))"0" else "","")
                        val isSpotlightSet=isSpotlightLift && i==firstPendingIdx
                        val rowBg by animateColorAsState(
                            targetValue=if(s.done)Paper.tint else Color.Transparent,
                            animationSpec=tween(220),
                            label="set_bg_$i"
                        )
                        val checkScale by animateFloatAsState(
                            targetValue=if(s.done)1f else 0.94f,
                            animationSpec=spring(dampingRatio=0.52f,stiffness=520f),
                            label="check_scale_$i"
                        )
                        val checkDraw by animateFloatAsState(
                            targetValue=if(s.done)1f else 0f,
                            animationSpec=tween(180),
                            label="check_draw_$i"
                        )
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
                                val rawBase=cur.reps.ifEmpty{hint.reps}.toIntOrNull()
                                val next=if(rawBase==null && delta>0) goalMinReps
                                    else ((rawBase ?: goalMinReps)+delta).coerceAtLeast(1)
                                val updated=cur.copy(reps=next.toString())
                                updated.copy(done=cur.done && updated.valid)
                            }
                        }
                        Column(Modifier.fillMaxWidth().background(rowBg,Paper.corner)){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.width(34.dp).height(48.dp).clickable{
                                    activeSetIdx=if(activeSetIdx==i)-1 else i
                                },contentAlignment=Alignment.CenterStart){
                                    val pillActive=activeSetIdx==i
                                    Box(Modifier.size(26.dp).clip(Paper.corner)
                                        .background(if(pillActive)Paper.action else Color.Transparent)
                                        .border(1.dp,when{pillActive->Paper.action;s.done->Paper.positive.copy(alpha=.35f);isSpotlightSet->Paper.strong;else->Paper.rule},Paper.corner),
                                        contentAlignment=Alignment.Center){
                                        Text("${i+1}",style=Paper.micro.copy(fontSize=11.5.sp),
                                            color=when{pillActive->Paper.onAction;s.done->Paper.positive;isSpotlightSet->Paper.ink;else->Paper.muted})
                                    }
                                }
                                NumberBox(
                                    value=s.kg,hint=hint.kg,label="重量",index=i,weight=true,done=s.done,
                                    spotlight=isSpotlightSet,onFocus={activeSetIdx=i}
                                ){v->
                                    modify{ cur->
                                        val updated=cur.copy(kg=v)
                                        updated.copy(done=cur.done && updated.valid)
                                    }
                                }
                                Text("×",style=Paper.micro,color=Paper.muted,modifier=Modifier.padding(horizontal=6.dp))
                                NumberBox(
                                    value=s.reps,hint=hint.reps,label="次数",index=i,weight=false,done=s.done,
                                    spotlight=isSpotlightSet,onFocus={activeSetIdx=i}
                                ){v->
                                    modify{ cur->
                                        val updated=cur.copy(reps=v)
                                        updated.copy(done=cur.done && updated.valid)
                                    }
                                }
                                Box(Modifier.width(48.dp).height(48.dp).semantics{
                                    contentDescription="第${i+1}组完成";role=Role.Checkbox
                                    toggleableState=androidx.compose.ui.state.ToggleableState(s.done)
                                }.clickable{
                                    val next=s.toggle(hint)
                                    if(s==next)message=if(s.reps.toIntOrNull()==0)"次数须大于 0" else "请填写重量和次数，自重可填 0"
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
                                    Canvas(Modifier.size(24.dp).graphicsLayer(scaleX=checkScale,scaleY=checkScale)
                                        .background(if(s.done)Paper.positive else Paper.elevated,Paper.corner)
                                        .border(1.dp,when{s.done->Paper.positive;isSpotlightSet->Paper.ink;else->Paper.strong},Paper.corner)){
                                        if(checkDraw>0f){
                                            val sw=2.dp.toPx()
                                            val p0=Offset(size.width*.2f,size.height*.51f)
                                            val p1=Offset(size.width*.44f,size.height*.74f)
                                            val p2=Offset(size.width*.81f,size.height*.26f)
                                            val seg1=(checkDraw/0.4f).coerceIn(0f,1f)
                                            drawLine(Color(0xFFFBF8F3),p0,Offset(p0.x+(p1.x-p0.x)*seg1,p0.y+(p1.y-p0.y)*seg1),sw,StrokeCap.Round)
                                            if(checkDraw>0.4f){
                                                val seg2=((checkDraw-0.4f)/0.6f).coerceIn(0f,1f)
                                                drawLine(Color(0xFFFBF8F3),p1,Offset(p1.x+(p2.x-p1.x)*seg2,p1.y+(p2.y-p1.y)*seg2),sw,StrokeCap.Round)
                                            }
                                        }
                                    }
                                }
                            }
                            AnimatedVisibility(visible=activeSetIdx==i){
                                Row(Modifier.fillMaxWidth().padding(bottom=6.dp),
                                    verticalAlignment=Alignment.CenterVertically){
                                    Spacer(Modifier.width(34.dp))
                                    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                        listOf("−$stepText" to {stepKg(stepDelta.negate())},"+$stepText" to {stepKg(stepDelta)}).forEach{(label,act)->
                                            Box(Modifier.weight(1f).height(42.dp).background(Paper.elevated,Paper.corner)
                                                .border(1.dp,Paper.rule,Paper.corner).clickable(onClick=act),
                                                contentAlignment=Alignment.Center){
                                                Text(label,style=Paper.micro,color=Paper.ink)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(20.dp))
                                    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                        listOf("−1次" to {stepReps(-1)},"+1次" to {stepReps(1)}).forEach{(label,act)->
                                            Box(Modifier.weight(1f).height(42.dp).background(Paper.elevated,Paper.corner)
                                                .border(1.dp,Paper.rule,Paper.corner).clickable(onClick=act),
                                                contentAlignment=Alignment.Center){
                                                Text(label,style=Paper.micro,color=Paper.ink)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(48.dp))
                                }
                            }
                        }
                    }
                }
                if(message.isNotEmpty())Text(message,style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(top=6.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    QuietAction("＋ 加一组",color=Paper.ink){change{it.copy(sets=it.sets+SetLine())}}
                }
            }
        }
        Rule(true)
    }
}

@Composable private fun RowScope.NumberBox(
    value:String,
    hint:String,
    label:String,
    index:Int,
    weight:Boolean,
    done:Boolean,
    spotlight:Boolean,
    onFocus:()->Unit,
    edit:(String)->Unit
){
    val focus=LocalFocusManager.current
    BasicTextField(
        value=value,
        onValueChange={raw->
            val s=raw.replace(',','.')
            if(if(weight)s.matches(Regex("[0-9]{0,4}(\\.[0-9]{0,3})?")) else s.matches(Regex("[0-9]{0,4}"))) edit(s)
        },
        singleLine=true,
        cursorBrush=SolidColor(Paper.action),
        modifier=Modifier.weight(1f).heightIn(min=48.dp)
            .onFocusChanged{if(it.isFocused)onFocus()}
            .semantics{contentDescription="第${index+1}组$label"},
        textStyle=Paper.number.copy(fontSize=16.sp,fontWeight=if(done)FontWeight.SemiBold else FontWeight.Normal,
            color=if(done)Paper.positive else Paper.ink,textAlign=TextAlign.Center),
        keyboardOptions=KeyboardOptions(keyboardType=if(weight)KeyboardType.Decimal else KeyboardType.Number,
            imeAction=if(weight)ImeAction.Next else ImeAction.Done),
        keyboardActions=KeyboardActions(onNext={focus.moveFocus(FocusDirection.Next)},onDone={focus.clearFocus()}),
        decorationBox={field->
            Box(Modifier.fillMaxWidth().height(40.dp)
                .background(when{done->Color.Transparent;spotlight->Paper.elevated;else->Paper.inset},Paper.corner)
                .border(if(spotlight && !done)1.dp else 0.dp,if(spotlight && !done)Paper.strong else Color.Transparent,Paper.corner)
                .padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                if(value.isEmpty())Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=15.sp),color=Paper.tick)
                field()
            }
        }
    )
}
