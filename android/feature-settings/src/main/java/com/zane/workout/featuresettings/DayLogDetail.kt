package com.zane.workout.featuresettings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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

    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        Row(
            Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Row(
                Modifier.heightIn(min=48.dp).clickable(onClick=back).padding(end=16.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                Canvas(Modifier.size(8.dp,12.dp)){
                    val sw=1.5.dp.toPx()
                    drawLine(Paper.ink,Offset(size.width*.8f,0f),Offset(size.width*.15f,center.y),sw,StrokeCap.Round)
                    drawLine(Paper.ink,Offset(size.width*.15f,center.y),Offset(size.width*.8f,size.height),sw,StrokeCap.Round)
                }
                Spacer(Modifier.width(5.dp))
                Text("返回",style=Paper.label.copy(fontSize=13.sp),color=Paper.ink)
            }
            Column(Modifier.weight(1f)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(dateTitle,style=Paper.title,maxLines=1)
                    if(isToday){
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "今日",
                            style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.SemiBold),
                            color=Paper.positive,
                            modifier=Modifier.background(Paper.tint,Paper.corner).padding(horizontal=6.dp,vertical=2.dp)
                        )
                    }
                }
                val sub=session?.title?.ifBlank{"自由训练"}.orEmpty()
                if(sub.isNotEmpty()){
                    Text(sub,style=Paper.caption,color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
            if(session!=null && session.lifts.isNotEmpty() && !isToday){
                QuietAction(if(editing)"完成" else "编辑",color=if(editing)Paper.positive else Paper.ink,align=Alignment.CenterEnd){
                    editing=!editing
                }
            }
        }
        Rule(true)

        if(session==null || session.lifts.isEmpty()){
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(Paper.gutter),
                verticalArrangement=Arrangement.spacedBy(12.dp)
            ){
                Text("无训练记录",style=Paper.subtitle,color=Paper.muted)
                if(isToday && onEditToday!=null){
                    OutlineAction("继续今日训练",fillWidth=true,onClick=onEditToday)
                }
            }
            return@Column
        }

        val totalSets=session.lifts.sumOf{it.workingTotal}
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
            Modifier.fillMaxWidth().weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter)
        ){
            Row(
                Modifier.fillMaxWidth().padding(vertical=16.dp),
                verticalAlignment=Alignment.Bottom,
                horizontalArrangement=Arrangement.SpaceBetween
            ){
                Row(Modifier.alignByBaseline()){
                    Text(kgText(session.volume),style=Paper.heroStat.copy(fontSize=30.sp,lineHeight=34.sp),
                        color=Paper.ink,modifier=Modifier.alignByBaseline())
                    Text(" kg",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                }
                Text("${session.count} / $totalSets 组 · ${session.lifts.size} 项",
                    style=Paper.number.copy(fontSize=13.sp),
                    color=if(session.count>0)Paper.positive else Paper.muted,
                    modifier=Modifier.alignByBaseline())
            }
            Rule()

            Column(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                FlowRow(
                    horizontalArrangement=Arrangement.spacedBy(8.dp),
                    verticalArrangement=Arrangement.spacedBy(6.dp)
                ){
                    regions.forEach{r->
                        val done=session.count>0 && r.completedSets>0
                        Text(
                            if(done)"${r.region} ${r.completedSets}组" else r.region,
                            style=Paper.caption.copy(fontSize=12.sp,fontWeight=if(done)FontWeight.SemiBold else FontWeight.Normal),
                            color=if(done)Paper.positive else Paper.muted,
                            modifier=Modifier.clip(Paper.corner)
                                .background(if(done)Paper.tint else Paper.inset)
                                .padding(horizontal=9.dp,vertical=4.dp)
                        )
                    }
                }
                if(primeSummary.isNotBlank()){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(6.dp).background(Paper.prime))
                        Spacer(Modifier.width(7.dp))
                        Text(primeSummary,style=Paper.caption.copy(lineHeight=18.sp),color=Paper.muted)
                    }
                }
            }
            Rule(true)

            val editLift:(Lift, (Lift)->Lift)->Unit = { lift, transform ->
                val latest=t.diary.value.days[date] ?: session
                latest.lifts.find{it.id==lift.id}?.let{ cur->
                    t.edit(latest.change(transform(cur)))
                }
            }

            if(editing){
                session.lifts.forEachIndexed{idx,lift->
                    if(idx>0)Rule()
                    LiftDetailBlock(t,d,lift,editing=true,onChange={f->editLift(lift,f)},onOpenExercise=onOpenExercise)
                }
            } else {
                completedLifts.forEachIndexed{idx,lift->
                    if(idx>0)Rule()
                    LiftDetailBlock(t,d,lift,editing=false,onChange={},onOpenExercise=onOpenExercise)
                }
                if(pendingLifts.isNotEmpty()){
                    if(completedLifts.isNotEmpty()){
                        Rule(true)
                        Text("计划中",style=Paper.caption,color=Paper.muted,
                            modifier=Modifier.padding(top=12.dp,bottom=2.dp))
                    }
                    pendingLifts.forEachIndexed{idx,lift->
                        if(idx>0)Rule()
                        LiftDetailBlock(t,d,lift,editing=false,onChange={},onOpenExercise=onOpenExercise)
                    }
                }
            }

            if(loggedStretches.isNotEmpty()){
                Spacer(Modifier.height(6.dp))
                Rule(true)
                Text("已拉伸",style=Paper.caption,color=Paper.positive,
                    modifier=Modifier.padding(top=12.dp,bottom=2.dp))
                loggedStretches.forEachIndexed{idx,s->
                    if(idx>0)Rule()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text(s.title,style=Paper.label,color=Paper.ink,modifier=Modifier.weight(1f))
                        Text(s.dose,style=Paper.number.copy(fontSize=12.5.sp),color=Paper.muted)
                        Spacer(Modifier.width(10.dp))
                        Text("✓",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                    }
                }
            }

            if(isToday && onEditToday!=null){
                Spacer(Modifier.height(14.dp))
                OutlineAction("继续今日训练",fillWidth=true,onClick=onEditToday)
            } else if(!isToday){
                Spacer(Modifier.height(16.dp))
                Rule()
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    OutlineAction("复用到今日"){
                        if(d.today.lifts.isNotEmpty()) confirmAction="reuse"
                        else {
                            t.reuseSessionToToday(date)
                            back()
                            onEditToday?.invoke()
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    QuietAction("删除记录",color=Paper.warning,align=Alignment.CenterEnd){confirmAction="delete"}
                }
            }
            Spacer(Modifier.height(36.dp))
        }
    }

    confirmAction?.let{action->
        androidx.compose.ui.window.Dialog(onDismissRequest={confirmAction=null}){
            Column(Modifier.background(Paper.elevated,Paper.card).border(1.dp,Paper.strong,Paper.card).padding(20.dp)){
                Text(
                    if(action=="delete")"删除 $dateTitle 的全部训练记录？"
                    else "用 $dateTitle 的动作清单替换今日训练？",
                    style=Paper.label
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",align=Alignment.CenterEnd){confirmAction=null}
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
    val liftVol=lift.sets.sumOf(SetLine::grams)
    val cue=d.notes[lift.fig].orEmpty()

    Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){
        Row(
            Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{onOpenExercise(lift.fig)},
            verticalAlignment=Alignment.CenterVertically
        ){
            if(doneLift)Box(Modifier.size(7.dp).background(Paper.positive))
            else Box(Modifier.size(7.dp).border(1.dp,Paper.tick))
            Spacer(Modifier.width(9.dp))
            Text(
                e.zh,
                style=Paper.title.copy(fontSize=18.sp,lineHeight=22.sp),
                color=if(doneLift)Paper.ink else Paper.muted,
                modifier=Modifier.weight(1f),
                maxLines=1,
                overflow=TextOverflow.Ellipsis
            )
            if(liftVol>0L){
                Text(
                    "${kgText(liftVol)} kg",
                    style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                    color=if(doneLift)Paper.ink else Paper.tick
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("${lift.completed}/${lift.workingTotal}",style=Paper.micro,color=Paper.muted)
            Text(" ›",style=Paper.title,color=Paper.tick)
        }
        Column(Modifier.fillMaxWidth().padding(start=16.dp)){
            var ord=0
            lift.sets.forEachIndexed{i,s->
                val label=if(s.warmup)"W" else (++ord).toString().padStart(2,'0')
                if(editing){
                    Row(
                        Modifier.fillMaxWidth().padding(vertical=3.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(6.dp)
                    ){
                        Text(label,style=Paper.micro,color=if(s.warmup)Paper.brass else Paper.tick,modifier=Modifier.width(24.dp))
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
                            textStyle=Paper.number.copy(fontSize=13.5.sp,color=Paper.ink,textAlign=TextAlign.Center),
                            modifier=Modifier.weight(1f).height(38.dp).background(Paper.inset,Paper.corner)
                                .padding(horizontal=6.dp),
                            decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                if(s.kg.isEmpty())Text("kg",style=Paper.micro,color=Paper.tick)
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
                            textStyle=Paper.number.copy(fontSize=13.5.sp,color=Paper.ink,textAlign=TextAlign.Center),
                            modifier=Modifier.weight(1f).height(38.dp).background(Paper.inset,Paper.corner)
                                .padding(horizontal=6.dp),
                            decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                if(s.reps.isEmpty())Text("次",style=Paper.micro,color=Paper.tick)
                                inner()
                            }}
                        )
                        Box(Modifier.size(38.dp).clickable{
                            onChange{l->l.copy(sets=l.sets.mapIndexed{j,old->
                                if(j==i) old.toggle(SetLine("0","")) else old
                            })}
                        },contentAlignment=Alignment.Center){
                            Text(if(s.done)"✓" else "○",style=Paper.label,color=if(s.done)Paper.positive else Paper.tick)
                        }
                    }
                } else {
                    val body=if(s.kg.isNotBlank() || s.reps.isNotBlank())"${s.kg.ifBlank{"—"}} × ${s.reps.ifBlank{"—"}}" else "— × —"
                    Row(
                        Modifier.fillMaxWidth().padding(vertical=4.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text(label,style=Paper.micro,color=if(s.warmup)Paper.brass else Paper.tick,modifier=Modifier.width(28.dp))
                        Text(
                            body,
                            style=Paper.number.copy(fontSize=13.5.sp),
                            color=if(s.done && s.warmup)Paper.brass else if(s.done)Paper.ink else Paper.muted,
                            modifier=Modifier.weight(1f)
                        )
                        if(s.done){
                            Text(
                                "✓",
                                style=Paper.caption.copy(fontSize=12.sp,fontWeight=FontWeight.SemiBold),
                                color=if(s.warmup)Paper.brass else Paper.positive
                            )
                        }
                    }
                }
            }
            if(cue.isNotBlank()){
                Row(
                    Modifier.fillMaxWidth().padding(top=6.dp,bottom=4.dp).height(IntrinsicSize.Min)
                ){
                    Box(Modifier.width(2.5.dp).fillMaxHeight().background(Paper.positive))
                    Text(
                        cue,
                        style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
                        color=Paper.muted,
                        modifier=Modifier.padding(start=10.dp,top=2.dp,bottom=2.dp)
                    )
                }
            }
        }
    }
}
