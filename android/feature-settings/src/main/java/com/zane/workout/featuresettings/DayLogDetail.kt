package com.zane.workout.featuresettings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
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

        val totalSets=session.lifts.sumOf{it.sets.size}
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
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter)
        ){
            // Single baseline KPI strip — zero redundant headers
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

            // Compact region chips + prime muscle line (zero "训练部位" / "主练肌群 ·" labels)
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

            completedLifts.forEachIndexed{idx,lift->
                if(idx>0)Rule()
                LiftDetailBlock(t,d,lift,onOpenExercise)
            }

            if(pendingLifts.isNotEmpty()){
                if(completedLifts.isNotEmpty()){
                    Rule(true)
                    Text("计划中",style=Paper.caption,color=Paper.muted,
                        modifier=Modifier.padding(top=12.dp,bottom=2.dp))
                }
                pendingLifts.forEachIndexed{idx,lift->
                    if(idx>0)Rule()
                    LiftDetailBlock(t,d,lift,onOpenExercise)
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
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable private fun LiftDetailBlock(
    t:Training,
    d:Diary,
    lift:Lift,
    onOpenExercise:(String)->Unit
){
    val e=t.exercises[lift.fig] ?: return
    val doneLift=lift.completed>0
    val liftVol=lift.sets.sumOf(SetLine::grams)
    val cue=d.notes[lift.fig].orEmpty()

    // Pure Editorial Ruled Layout — zero nested cards, zero repeated units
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
            Text("${lift.completed}/${lift.sets.size}",style=Paper.micro,color=Paper.muted)
            Text(" ›",style=Paper.title,color=Paper.tick)
        }
        Column(Modifier.fillMaxWidth().padding(start=16.dp)){
            lift.sets.forEachIndexed{i,s->
                val num=(i+1).toString().padStart(2,'0')
                val body=if(s.kg.isNotBlank() || s.reps.isNotBlank())"${s.kg.ifBlank{"—"}} × ${s.reps.ifBlank{"—"}}" else "—"
                Row(
                    Modifier.fillMaxWidth().padding(vertical=4.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Text(num,style=Paper.micro,color=Paper.tick,modifier=Modifier.width(28.dp))
                    Text(
                        body,
                        style=Paper.number.copy(fontSize=13.5.sp),
                        color=if(s.done)Paper.ink else Paper.muted,
                        modifier=Modifier.weight(1f)
                    )
                    Text(
                        if(s.done)"✓" else "—",
                        style=Paper.caption.copy(fontSize=12.sp,fontWeight=if(s.done)FontWeight.SemiBold else FontWeight.Normal),
                        color=if(s.done)Paper.positive else Paper.tick
                    )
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
