package com.zane.workout.featuresettings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DayLogDetail(
    t:Training,
    d:Diary,
    date:String,
    back:()->Unit,
    onOpenExercise:(String)->Unit,
    onEditToday:(()->Unit)?=null
){
    BackHandler(onBack=back)
    var editing by rememberSaveable(date){mutableStateOf(false)}
    var confirmAction by remember{mutableStateOf<String?>(null)} // "delete" | "reuse"
    val parsed=remember(date){runCatching{LocalDate.parse(date)}.getOrNull()}
    val dateTitle=if(parsed!=null){
        val week="周"+"一二三四五六日"[parsed.dayOfWeek.value-1]
        "${parsed.monthValue}月${parsed.dayOfMonth}日 $week"
    } else date
    val session=d.days[date]
    val isToday=date==d.date
    val comparison=remember(d,date){if(isToday)d else d.copy(date=date)}

    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        Row(
            Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            CircleIconButton("返回",containerColor=Paper.elevated,onClick=back){
                Canvas(Modifier.size(16.dp)){
                    val sw=2.dp.toPx()
                    drawLine(Paper.ink,Offset(size.width*.65f,size.height*.18f),Offset(size.width*.28f,center.y),sw,StrokeCap.Round)
                    drawLine(Paper.ink,Offset(size.width*.28f,center.y),Offset(size.width*.65f,size.height*.82f),sw,StrokeCap.Round)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(dateTitle,style=Paper.title,maxLines=1)
                    if(isToday){
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "今日",
                            style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.SemiBold),
                            color=Paper.positive,
                            modifier=Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=7.dp,vertical=2.dp)
                        )
                    }
                }
                val sub=session?.title?.ifBlank{"自由训练"}.orEmpty()
                if(sub.isNotEmpty()){
                    Text(sub,style=Paper.caption,color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
            if(session!=null && session.lifts.isNotEmpty() && !isToday){
                OutlineAction(
                    text=if(editing)"完成" else "编辑",
                    selected=editing,
                    activeColor=Paper.positive
                ){ editing=!editing }
            }
        }

        if(session==null || session.lifts.isEmpty()){
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(Paper.gutter),
                verticalArrangement=Arrangement.spacedBy(12.dp)
            ){
                StudioCard(modifier=Modifier.fillMaxWidth()){
                    Text("无训练记录",style=Paper.subtitle,color=Paper.muted)
                }
                if(isToday && onEditToday!=null){
                    PrimaryAction("继续今日训练",Modifier.fillMaxWidth(),onClick=onEditToday)
                }
            }
            return@Column
        }

        val regions=remember(session,t.exercises){session.regionBreakdown(t.exercises)}
        val primeSummary=remember(session,t.book.sex){
            val active=session.lifts.filter{it.completed>0}.ifEmpty{session.lifts}
            val primeIds=active.flatMap{t.exercises[it.fig]?.roles?.get(t.book.sex)?.prime.orEmpty()}.distinct()
            if(primeIds.isEmpty())"" else t.catalog.nodes.getValue(t.book.sex).summary(primeIds)
        }
        val completedLifts=session.lifts.filter{it.completed>0}
        val pendingLifts=session.lifts.filter{it.completed==0}
        val loggedStretches=remember(session,t.stretches){
            t.stretches.filter{it.id in session.doneStretches}
        }

        Column(
            Modifier.fillMaxWidth().weight(1f).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal=Paper.gutter,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)
        ){
            // Summary hero card
            StudioCard(modifier=Modifier.fillMaxWidth()){
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment=Alignment.Bottom,
                    horizontalArrangement=Arrangement.SpaceBetween
                ){
                    Row(Modifier.alignByBaseline()){
                        Text(session.count.toString(),style=Paper.heroStat.copy(fontSize=34.sp,lineHeight=38.sp),
                            color=Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" 正式组",style=Paper.micro,color=Paper.tertiary,modifier=Modifier.alignByBaseline())
                    }
                    Box(
                        Modifier.clip(Paper.pill)
                            .background(if(session.count>0) Paper.tint else Paper.inset)
                            .padding(horizontal=11.dp,vertical=5.dp)
                    ){
                        Text(
                            "${session.activeExercises} 个动作已练",
                            style=Paper.number.copy(fontSize=12.sp,fontWeight=FontWeight.SemiBold),
                            color=if(session.count>0) Paper.positive else Paper.muted
                        )
                    }
                }
                if(regions.isNotEmpty()){
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement=Arrangement.spacedBy(8.dp),
                        verticalArrangement=Arrangement.spacedBy(6.dp)
                    ){
                        regions.forEach{r->
                            val done=session.count>0 && r.completedSets>0
                            Text(
                                if(done)"${r.region} ${r.completedSets}组" else r.region,
                                style=Paper.caption.copy(fontSize=12.sp,fontWeight=if(done) FontWeight.SemiBold else FontWeight.Normal),
                                color=if(done) Paper.positive else Paper.muted,
                                modifier=Modifier.clip(Paper.pill)
                                    .background(if(done) Paper.tint else Paper.inset)
                                    .padding(horizontal=10.dp,vertical=4.dp)
                            )
                        }
                    }
                }
                if(primeSummary.isNotBlank()){
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.prime))
                        Spacer(Modifier.width(7.dp))
                        Text(primeSummary,style=Paper.caption.copy(lineHeight=18.sp),color=Paper.muted)
                    }
                }
            }

            val editLift:(Lift, (Lift)->Lift)->Unit = { lift, transform ->
                val latest=t.diary.value.days[date] ?: session
                latest.lifts.find{it.id==lift.id}?.let{ cur->
                    t.edit(latest.change(transform(cur)))
                }
            }

            if(editing){
                session.lifts.forEach{lift->
                    LiftDetailBlock(t,comparison,lift,editing=true,onChange={f->editLift(lift,f)},onOpenExercise=onOpenExercise)
                }
            } else {
                completedLifts.forEach{lift->
                    LiftDetailBlock(t,comparison,lift,editing=false,onChange={},onOpenExercise=onOpenExercise)
                }
                if(pendingLifts.isNotEmpty()){
                    if(completedLifts.isNotEmpty()){
                        SectionEyebrow("未完成项",modifier=Modifier.padding(top=4.dp))
                    }
                    pendingLifts.forEach{lift->
                        LiftDetailBlock(t,comparison,lift,editing=false,onChange={},onOpenExercise=onOpenExercise)
                    }
                }
            }

            if(loggedStretches.isNotEmpty()){
                SectionEyebrow("已完成拉伸",modifier=Modifier.padding(top=4.dp))
                StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                    loggedStretches.forEachIndexed{idx,s->
                        if(idx>0) Rule()
                        Row(
                            Modifier.fillMaxWidth().padding(vertical=10.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            Text(s.title,style=Paper.subtitle.copy(fontSize=15.sp),color=Paper.ink,modifier=Modifier.weight(1f))
                            Text(s.dose,style=Paper.number.copy(fontSize=12.5.sp),color=Paper.muted)
                            Spacer(Modifier.width(10.dp))
                            Text("✓",style=Paper.caption.copy(fontWeight=FontWeight.Bold),color=Paper.positive)
                        }
                    }
                }
            }

            if(isToday && onEditToday!=null){
                Spacer(Modifier.height(4.dp))
                PrimaryAction("继续今日训练",Modifier.fillMaxWidth(),onClick=onEditToday)
            } else if(!isToday){
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    PrimaryAction("复用到今日",Modifier.weight(1f)){
                        if(d.today.lifts.isNotEmpty()) confirmAction="reuse"
                        else {
                            t.reuseSessionToToday(date)
                            back()
                            onEditToday?.invoke()
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    QuietAction("删除记录",color=Paper.warning,align=Alignment.CenterEnd){confirmAction="delete"}
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    confirmAction?.let{action->
        androidx.compose.ui.window.Dialog(onDismissRequest={confirmAction=null}){
            StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(22.dp)){
                Text(
                    if(action=="delete")"删除 $dateTitle 的全部训练记录？"
                    else "用 $dateTitle 的动作清单替换今日训练？",
                    style=Paper.label.copy(lineHeight=22.sp)
                )
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",color=Paper.muted,align=Alignment.CenterEnd){confirmAction=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("确认"){
                        confirmAction=null
                        if(action=="delete"){
                            t.deleteSession(date)
                            back()
                        } else {
                            t.reuseSessionToToday(date)
                            back()
                            onEditToday?.invoke()
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun LiftDetailBlock(
    t:Training,
    d:Diary,
    lift:Lift,
    editing:Boolean,
    onChange:((Lift)->Lift)->Unit,
    onOpenExercise:(String)->Unit
){
    val e=t.exercises[lift.fig] ?: return
    val doneLift=lift.completed>0
    val previous=d.last(lift.fig)
    val cue=d.notes[lift.fig].orEmpty()

    StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(16.dp)){
        Row(
            Modifier.fillMaxWidth().heightIn(min=40.dp).clickable{onOpenExercise(lift.fig)},
            verticalAlignment=Alignment.CenterVertically
        ){
            Box(
                Modifier.size(8.dp).clip(CircleShape)
                    .background(if(doneLift) Paper.positive else Paper.tick)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                e.zh,
                style=Paper.title.copy(fontSize=16.5.sp),
                color=if(doneLift) Paper.ink else Paper.muted,
                modifier=Modifier.weight(1f),
                maxLines=1,
                overflow=TextOverflow.Ellipsis
            )
            Text("${lift.completed} 组",style=Paper.micro,color=Paper.muted)
            Spacer(Modifier.width(4.dp))
            Text("›",style=Paper.title,color=Paper.tick)
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
            var ord=0
            lift.sets.forEachIndexed{i,s->
                val label=if(s.warmup)"W" else (++ord).toString()
                if(editing){
                    Row(
                        Modifier.fillMaxWidth().padding(vertical=2.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(6.dp)
                    ){
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).background(if(s.warmup) Paper.brass.copy(alpha=0.14f) else Paper.inset),
                            contentAlignment=Alignment.Center
                        ){
                            Text(label,style=Paper.micro,color=if(s.warmup) Paper.brass else Paper.muted)
                        }
                        BasicTextField(
                            value=s.kg,
                            onValueChange={raw->
                                val v=raw.replace(',','.')
                                if(v.matches(Regex("[0-9]{0,4}(\\.[0-9]{0,3})?"))){
                                    onChange{l->l.copy(sets=l.sets.mapIndexed{j,old->
                                        if(j==i) old.copy(kg=v,done=old.done && old.copy(kg=v).valid) else old
                                    })}
                                }
                            },
                            singleLine=true,
                            cursorBrush=SolidColor(Paper.action),
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                            textStyle=Paper.number.copy(fontSize=14.sp,color=Paper.ink,textAlign=TextAlign.Center),
                            modifier=Modifier.weight(1f).height(40.dp).clip(Paper.corner).background(Paper.inset)
                                .padding(horizontal=8.dp),
                            decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                if(s.kg.isEmpty()) Text("kg",style=Paper.micro,color=Paper.tick)
                                inner()
                            }}
                        )
                        Text("×",style=Paper.micro,color=Paper.muted)
                        BasicTextField(
                            value=s.reps,
                            onValueChange={raw->
                                if(raw.matches(Regex("[0-9]{0,4}"))){
                                    onChange{l->l.copy(sets=l.sets.mapIndexed{j,old->
                                        if(j==i) old.copy(reps=raw,done=old.done && old.copy(reps=raw).valid) else old
                                    })}
                                }
                            },
                            singleLine=true,
                            cursorBrush=SolidColor(Paper.action),
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                            textStyle=Paper.number.copy(fontSize=14.sp,color=Paper.ink,textAlign=TextAlign.Center),
                            modifier=Modifier.weight(1f).height(40.dp).clip(Paper.corner).background(Paper.inset)
                                .padding(horizontal=8.dp),
                            decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                if(s.reps.isEmpty()) Text("次",style=Paper.micro,color=Paper.tick)
                                inner()
                            }}
                        )
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(if(s.done) Paper.positive else Color.Transparent)
                                .border(if(s.done) 0.dp else 1.5.dp, if(s.done) Color.Transparent else Paper.strong, CircleShape)
                                .clickable{
                                    onChange{l->l.copy(sets=l.sets.mapIndexed{j,old->
                                        if(j==i) old.toggle(SetLine("0","")) else old
                                    })}
                                },
                            contentAlignment=Alignment.Center
                        ){
                            if(s.done) Text("✓",style=Paper.caption.copy(fontWeight=FontWeight.Bold),color=Color.White)
                        }
                    }
                } else {
                    val prev=if(s.done && !s.warmup)previous.getOrNull(ord-1)?.takeIf{it.done} else null
                    val body=if(s.valid)s.performance() else if(s.kg.isNotBlank() || s.reps.isNotBlank())"${s.kg.ifBlank{"—"}} × ${s.reps.ifBlank{"—"}}" else "— × —"
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if(s.done && !s.warmup) Paper.tint.copy(alpha=0.55f) else Paper.canvas)
                            .padding(horizontal=10.dp,vertical=7.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text(label,style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),color=if(s.warmup) Paper.brass else Paper.tertiary,modifier=Modifier.width(24.dp))
                        Text(
                            body,
                            style=Paper.number.copy(fontSize=13.5.sp),
                            color=if(s.done && s.warmup) Paper.brass else if(s.done) Paper.ink else Paper.muted,
                            modifier=Modifier.weight(1f)
                        )
                        if(prev!=null){
                            Text("上次 ${prev.performance()}",style=Paper.micro,color=Paper.muted,
                                modifier=Modifier.weight(1f))
                        }
                        if(s.done){
                            Text(
                                "✓",
                                style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=FontWeight.Bold),
                                color=if(s.warmup) Paper.brass else Paper.positive
                            )
                        }
                    }
                }
            }
            if(cue.isNotBlank()){
                Row(
                    Modifier.fillMaxWidth().padding(top=4.dp).clip(RoundedCornerShape(10.dp))
                        .background(Paper.inset).padding(horizontal=10.dp,vertical=7.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.positive))
                    Spacer(Modifier.width(8.dp))
                    Text(cue,style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.muted)
                }
            }
        }
    }
}
