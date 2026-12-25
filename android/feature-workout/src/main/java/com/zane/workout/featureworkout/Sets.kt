package com.zane.workout.featureworkout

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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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

private val PlateDarkFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToScale(0.76f, 0.73f, 0.70f, 1f)
})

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
    // -1 = toolbar only (no keyboard), 0 = focus kg, 1 = focus reps
    var activeField by remember(lift.id){mutableIntStateOf(-1)}
    val coach=LocalCoach.current
    val haptic=LocalHapticFeedback.current
    val focus=LocalFocusManager.current
    val plateRes=LocalPlate.current(e.fig)
    val allDone=lift.allDone
    val workingTotal=lift.workingTotal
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

    LaunchedEffect(collapseSignal,allDone){
        if(collapseSignal && allDone) {
            expanded=false
            activeSetIdx=-1
            activeField=-1
        }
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
                    append("${lift.completed}/$workingTotal 组")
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
                Box(Modifier.size(48.dp).clip(Paper.corner)
                    .clickable{view(false)}
                    .semantics{contentDescription="查看3D解剖"},
                    contentAlignment=Alignment.Center){
                    Image(painterResource(plateRes),null,Modifier.fillMaxSize(),
                        contentScale=ContentScale.Fit,
                        colorFilter=if(Paper.dark)PlateDarkFilter else null)
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f).clickable{expanded=false;activeSetIdx=-1;activeField=-1}.heightIn(min=48.dp),
                verticalArrangement=Arrangement.Center){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(e.zh,style=Paper.title,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                    Spacer(Modifier.width(7.dp))
                    Canvas(Modifier.size(width=9.dp,height=5.dp)){
                        val sw=1.4.dp.toPx()
                        drawLine(Paper.muted,Offset(0f,size.height),Offset(size.width*.5f,0f),sw,StrokeCap.Round)
                        drawLine(Paper.muted,Offset(size.width*.5f,0f),Offset(size.width,size.height),sw,StrokeCap.Round)
                    }
                }
                Text("${lift.completed}/$workingTotal 组 · ${lift.goal} 次",
                    style=Paper.micro,color=if(allDone)Paper.positive else Paper.muted,
                    maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=2.dp))
            }
            if(plateRes==0){
                Spacer(Modifier.width(6.dp))
                OutlineAction("3D",minWidth=42.dp){view(false)}
            }
            Spacer(Modifier.width(6.dp))
            AiBadge("纠偏",outlined=true,minWidth=56.dp){coach(e.fig)}
            Box(Modifier.size(48.dp).clickable{menuOpen=true}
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
                        onClick={menuOpen=false;expanded=false;activeSetIdx=-1;activeField=-1})
                    DropdownMenuItem(text={Text("移除动作",style=Paper.label,color=Paper.warning)},
                        onClick={menuOpen=false;delete()})
                }
            }
        }
        Column(Modifier.fillMaxWidth()){
            Row(Modifier.fillMaxWidth().padding(top=6.dp,bottom=8.dp),
                verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(2.dp).height(14.dp).background(if(note.isNullOrBlank())Paper.strong else Paper.brass))
                Spacer(Modifier.width(8.dp))
                Text(if(note.isNullOrBlank())e.reminder else note,modifier=Modifier.weight(1f),
                    style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=17.sp),
                    color=if(note.isNullOrBlank())Paper.muted else Paper.ink,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(bottom=2.dp),verticalAlignment=Alignment.CenterVertically){
                Spacer(Modifier.width(48.dp))
                Text("上次",style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                    textAlign=TextAlign.Center,modifier=Modifier.width(50.dp))
                Text("kg",style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                    textAlign=TextAlign.Center,modifier=Modifier.weight(1f))
                Spacer(Modifier.width(14.dp))
                Text("次",style=Paper.micro.copy(fontSize=10.sp),color=Paper.tertiary,
                    textAlign=TextAlign.Center,modifier=Modifier.weight(0.84f))
                Spacer(Modifier.width(48.dp))
            }
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                var workingOrd=0
                lift.sets.forEachIndexed { i,s->
                    val ord=if(s.warmup) -1 else workingOrd++
                    val prevWorking=if(ord>=0) previous.getOrNull(ord) else null
                    val prior=if(s.warmup)null else prevWorking ?: lift.sets.take(i).lastOrNull{it.done && !it.warmup} ?: previous.lastOrNull()
                    val hint=prior?:SetLine(if(e.equipment in listOf("自重","单杠"))"0" else "","")
                    val isPr=s.done && !s.warmup && prevWorking!=null && prevWorking.grams>0L && s.grams>prevWorking.grams
                    val isSpotlightSet=isSpotlightLift && i==firstPendingIdx
                    val isRowActive=activeSetIdx==i
                    val rowBg=when{
                        s.done && s.warmup -> Paper.inset
                        s.done -> Paper.tint
                        else -> Color.Transparent
                    }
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
                            val next=if(rawBase==null && s.warmup)1
                                else if(rawBase==null && delta>0) goalMinReps
                                else ((rawBase ?: goalMinReps)+delta).coerceAtLeast(1)
                            val updated=cur.copy(reps=next.toString())
                            updated.copy(done=cur.done && updated.valid)
                        }
                    }
                    Column(Modifier.fillMaxWidth().background(rowBg,Paper.corner)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(48.dp).semantics{contentDescription="第${i+1}组设置"}.clickable{
                                if(isRowActive){
                                    focus.clearFocus()
                                    activeSetIdx=-1
                                    activeField=-1
                                } else {
                                    focus.clearFocus()
                                    activeSetIdx=i
                                    activeField=-1
                                }
                            },contentAlignment=Alignment.CenterStart){
                                Box(Modifier.size(25.dp).clip(Paper.corner)
                                    .background(when{
                                        isRowActive->Paper.action
                                        s.warmup->Paper.inset
                                        else->Color.Transparent
                                    })
                                    .border(1.dp,when{
                                        isRowActive->Paper.action
                                        s.warmup->Paper.brass
                                        s.done->Paper.positive.copy(alpha=.35f)
                                        isSpotlightSet->Paper.strong
                                        else->Paper.rule
                                    },Paper.corner),
                                    contentAlignment=Alignment.Center){
                                    Text(if(s.warmup)"W" else "${ord+1}",
                                        style=Paper.micro.copy(fontSize=11.sp,fontWeight=if(s.warmup)FontWeight.SemiBold else FontWeight.Normal),
                                        color=when{
                                            isRowActive->Paper.onAction
                                            s.warmup->Paper.brass
                                            s.done->Paper.positive
                                            isSpotlightSet->Paper.ink
                                            else->Paper.muted
                                        })
                                }
                            }
                            Box(Modifier.width(50.dp).padding(horizontal=2.dp),contentAlignment=Alignment.Center){
                                val prevText=when{
                                    s.warmup -> "热身"
                                    prevWorking!=null && prevWorking.kg.isNotEmpty() && prevWorking.reps.isNotEmpty() ->
                                        "${prevWorking.kg}×${prevWorking.reps}"
                                    else -> "—"
                                }
                                Text(
                                    prevText,
                                    style=Paper.number.copy(fontSize=10.5.sp),
                                    color=if(isPr)Paper.brass else Paper.tick,
                                    maxLines=1,
                                    overflow=TextOverflow.Clip
                                )
                            }
                            if(isRowActive){
                                ActiveNumberBox(
                                    value=s.kg,hint=hint.kg,label="重量",index=i,weight=true,done=s.done,
                                    spotlight=isSpotlightSet,warmup=s.warmup,
                                    autoFocus=activeField==0,
                                    onFocus={activeField=0},
                                    onNext={activeField=1}
                                ){v->
                                    modify{ cur->
                                        val updated=cur.copy(kg=v)
                                        updated.copy(done=cur.done && updated.valid)
                                    }
                                }
                                Text("×",style=Paper.micro,
                                    color=if(isSpotlightSet)Paper.ink else Paper.muted,
                                    modifier=Modifier.width(14.dp),textAlign=TextAlign.Center)
                                ActiveNumberBox(
                                    value=s.reps,hint=hint.reps,label="次数",index=i,weight=false,done=s.done,
                                    spotlight=isSpotlightSet,warmup=s.warmup,weightFrac=0.84f,
                                    autoFocus=activeField==1,
                                    onFocus={activeField=1},
                                    onNext={focus.clearFocus();activeField=-1}
                                ){v->
                                    modify{ cur->
                                        val updated=cur.copy(reps=v)
                                        updated.copy(done=cur.done && updated.valid)
                                    }
                                }
                            } else {
                                LightNumberSlot(
                                    value=s.kg,hint=hint.kg,label="重量",index=i,done=s.done,
                                    spotlight=isSpotlightSet,warmup=s.warmup
                                ){activeSetIdx=i;activeField=0}
                                Text("×",style=Paper.micro,
                                    color=if(isSpotlightSet)Paper.ink else Paper.muted,
                                    modifier=Modifier.width(14.dp),textAlign=TextAlign.Center)
                                LightNumberSlot(
                                    value=s.reps,hint=hint.reps,label="次数",index=i,done=s.done,
                                    spotlight=isSpotlightSet,warmup=s.warmup,weightFrac=0.84f
                                ){activeSetIdx=i;activeField=1}
                            }
                            Box(Modifier.size(48.dp).semantics{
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
                                        activeField=-1
                                        if(!s.warmup) onSetChecked()
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },contentAlignment=Alignment.CenterEnd){
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    if(isPr){
                                        Text("↑",style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.Bold),
                                            color=Paper.brass,modifier=Modifier.padding(end=2.dp))
                                    }
                                    val fillCol=if(s.warmup)Paper.brass else Paper.positive
                                    Canvas(Modifier.size(23.dp)
                                        .background(if(s.done)fillCol else Paper.elevated,Paper.corner)
                                        .border(1.dp,when{s.done->fillCol;isSpotlightSet->Paper.ink;else->Paper.strong},Paper.corner)){
                                        if(s.done){
                                            val sw=2.dp.toPx()
                                            val p0=Offset(size.width*.2f,size.height*.51f)
                                            val p1=Offset(size.width*.44f,size.height*.74f)
                                            val p2=Offset(size.width*.81f,size.height*.26f)
                                            drawLine(Color(0xFFFBF8F3),p0,p1,sw,StrokeCap.Round)
                                            drawLine(Color(0xFFFBF8F3),p1,p2,sw,StrokeCap.Round)
                                        }
                                    }
                                }
                            }
                        }
                        if(isRowActive){
                            Row(Modifier.fillMaxWidth().padding(bottom=6.dp),
                                verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(48.dp).clip(Paper.corner)
                                    .semantics{contentDescription=if(s.warmup)"改为正式组" else "改为热身组"}
                                    .background(if(s.warmup)Paper.brass else Paper.elevated)
                                    .border(1.dp,if(s.warmup)Paper.brass else Paper.rule,Paper.corner)
                                    .clickable{modify{cur->cur.copy(warmup=!cur.warmup)}},
                                    contentAlignment=Alignment.Center){
                                    Text("W",style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),
                                        color=if(s.warmup)Color(0xFFFBF8F3) else Paper.muted)
                                }
                                Spacer(Modifier.width(6.dp))
                                Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                    listOf("−$stepText" to {stepKg(stepDelta.negate())},"+$stepText" to {stepKg(stepDelta)}).forEach{(label,act)->
                                        Box(Modifier.weight(1f).height(48.dp).background(Paper.elevated,Paper.corner)
                                            .border(1.dp,Paper.rule,Paper.corner).clickable(onClick=act),
                                            contentAlignment=Alignment.Center){
                                            Text(label,style=Paper.micro,color=Paper.ink)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Row(Modifier.weight(0.84f),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                    listOf("−1次" to {stepReps(-1)},"+1次" to {stepReps(1)}).forEach{(label,act)->
                                        Box(Modifier.weight(1f).height(48.dp).background(Paper.elevated,Paper.corner)
                                            .border(1.dp,Paper.rule,Paper.corner).clickable(onClick=act),
                                            contentAlignment=Alignment.Center){
                                            Text(label,style=Paper.micro,color=Paper.ink)
                                        }
                                    }
                                }
                                if(lift.sets.size>1){
                                    QuietAction("删除",Paper.warning,Alignment.CenterEnd,Modifier.width(48.dp)){
                                        activeSetIdx=-1;activeField=-1;removeSet(i)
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
            }
        }
        Rule(true)
    }
}

@Composable private fun RowScope.LightNumberSlot(
    value:String,
    hint:String,
    label:String,
    index:Int,
    done:Boolean,
    spotlight:Boolean,
    warmup:Boolean=false,
    weightFrac:Float=1f,
    onTap:()->Unit
){
    val doneColor=if(warmup)Paper.brass else Paper.positive
    Box(
        Modifier.weight(weightFrac).heightIn(min=48.dp)
            .clickable(onClick=onTap)
            .semantics{contentDescription="第${index+1}组$label"},
        contentAlignment=Alignment.Center
    ){
        Box(
            Modifier.fillMaxWidth().height(40.dp)
                .background(when{done->Color.Transparent;spotlight->Paper.elevated;else->Paper.inset},Paper.corner)
                .border(
                    width=if(spotlight && !done)1.dp else 0.dp,
                    color=if(spotlight && !done)Paper.strong else Color.Transparent,
                    shape=Paper.corner
                )
                .padding(horizontal=6.dp),
            contentAlignment=Alignment.Center
        ){
            if(value.isEmpty()){
                Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=14.5.sp),color=Paper.tick,maxLines=1)
            } else {
                Text(
                    value,
                    style=Paper.number.copy(
                        fontSize=15.5.sp,
                        fontWeight=if(done)FontWeight.SemiBold else FontWeight.Normal,
                        textAlign=TextAlign.Center
                    ),
                    color=if(done)doneColor else Paper.ink,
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
    spotlight:Boolean,
    warmup:Boolean=false,
    weightFrac:Float=1f,
    autoFocus:Boolean=false,
    onFocus:()->Unit,
    onNext:()->Unit,
    edit:(String)->Unit
){
    val requester=remember{FocusRequester()}
    var focused by remember{mutableStateOf(false)}
    val doneColor=if(warmup)Paper.brass else Paper.positive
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
        textStyle=Paper.number.copy(fontSize=15.5.sp,fontWeight=if(done)FontWeight.SemiBold else FontWeight.Normal,
            color=if(done)doneColor else Paper.ink,textAlign=TextAlign.Center),
        keyboardOptions=KeyboardOptions(keyboardType=if(weight)KeyboardType.Decimal else KeyboardType.Number,
            imeAction=if(weight)ImeAction.Next else ImeAction.Done),
        keyboardActions=KeyboardActions(onNext={onNext()},onDone={onNext()}),
        decorationBox={field->
            Box(Modifier.fillMaxWidth().height(40.dp)
                .background(when{done->Color.Transparent;focused || spotlight->Paper.elevated;else->Paper.inset},Paper.corner)
                .border(
                    width=when{focused->1.5.dp;spotlight && !done->1.dp;else->0.dp},
                    color=when{focused->Paper.ink;spotlight && !done->Paper.strong;else->Color.Transparent},
                    shape=Paper.corner
                )
                .padding(horizontal=6.dp),contentAlignment=Alignment.Center){
                if(value.isEmpty())Text(hint.ifEmpty{"—"},style=Paper.number.copy(fontSize=14.5.sp),color=Paper.tick)
                field()
            }
        }
    )
}
