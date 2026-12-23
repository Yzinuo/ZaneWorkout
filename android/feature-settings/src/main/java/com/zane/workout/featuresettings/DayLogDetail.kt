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
                val sub=session?.title?.ifBlank{"自由训练"} ?: "无训练记录"
                Text(sub,style=Paper.caption,color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        Rule(true)

        if(session==null || session.lifts.isEmpty()){
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(Paper.gutter),
                verticalArrangement=Arrangement.spacedBy(12.dp)
            ){
                Text("该日无训练记录",style=Paper.subtitle,color=Paper.muted)
                if(isToday && onEditToday!=null){
                    OutlineAction("前往「今日训练」开始记录 ›",fillWidth=true,onClick=onEditToday)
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
        val stretches=remember(session,t.book.sex){t.recommend(session,t.book.sex)}

        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter)
        ){
            Row(
                Modifier.fillMaxWidth().padding(vertical=16.dp),
                horizontalArrangement=Arrangement.SpaceBetween
            ){
                Column{
                    Text("总容量",style=Paper.caption,color=Paper.muted)
                    Row(Modifier.padding(top=2.dp)){
                        Text(kgText(session.volume),style=Paper.heroStat.copy(fontSize=26.sp,lineHeight=30.sp),
                            color=Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" kg",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                    }
                }
                Column(horizontalAlignment=Alignment.CenterHorizontally){
                    Text("完成组数",style=Paper.caption,color=Paper.muted)
                    Row(Modifier.padding(top=2.dp)){
                        Text("${session.count}",style=Paper.heroStat.copy(fontSize=26.sp,lineHeight=30.sp),
                            color=if(session.count>0)Paper.positive else Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" / $totalSets",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                    }
                }
                Column(horizontalAlignment=Alignment.End){
                    Text("训练动作",style=Paper.caption,color=Paper.muted)
                    Row(Modifier.padding(top=2.dp)){
                        Text("${session.lifts.size}",style=Paper.heroStat.copy(fontSize=26.sp,lineHeight=30.sp),
                            color=Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" 项",style=Paper.caption,color=Paper.muted,modifier=Modifier.alignByBaseline())
                    }
                }
            }
            Rule()

            Column(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("训练部位",style=Paper.caption,color=Paper.muted)
                FlowRow(
                    horizontalArrangement=Arrangement.spacedBy(8.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)
                ){
                    regions.forEach{r->
                        val done=session.count>0 && r.completedSets>0
                        val text=if(done)"${r.region} · ${r.completedSets}组" else "${r.region} · ${r.plannedSets}组 计划"
                        Text(
                            text,
                            style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=if(done)FontWeight.SemiBold else FontWeight.Normal),
                            color=if(done)Paper.positive else Paper.muted,
                            modifier=Modifier.clip(Paper.corner)
                                .background(if(done)Paper.tint else Paper.inset)
                                .padding(horizontal=10.dp,vertical=5.dp)
                        )
                    }
                }
                if(primeSummary.isNotBlank()){
                    Text("主练肌群 · $primeSummary",style=Paper.caption.copy(lineHeight=18.sp),color=Paper.muted)
                }
            }
            Rule(true)

            if(completedLifts.isNotEmpty()){
                Text("已完成动作明细",style=Paper.caption,color=Paper.positive,
                    modifier=Modifier.padding(top=14.dp,bottom=4.dp))
                completedLifts.forEachIndexed{idx,lift->
                    if(idx>0)Rule()
                    LiftDetailBlock(t,d,lift,onOpenExercise)
                }
            }

            if(pendingLifts.isNotEmpty()){
                if(completedLifts.isNotEmpty())Rule(true)
                Text("未打卡计划",style=Paper.caption,color=Paper.muted,
                    modifier=Modifier.padding(top=14.dp,bottom=4.dp))
                pendingLifts.forEachIndexed{idx,lift->
                    if(idx>0)Rule()
                    LiftDetailBlock(t,d,lift,onOpenExercise)
                }
            }

            if(stretches.isNotEmpty()){
                Spacer(Modifier.height(8.dp))
                Rule(true)
                Text("当日关联拉伸",style=Paper.caption,color=Paper.positive,
                    modifier=Modifier.padding(top=14.dp,bottom=4.dp))
                stretches.forEachIndexed{idx,s->
                    if(idx>0)Rule()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Column(Modifier.weight(1f)){
                            Text(s.title,style=Paper.label,color=Paper.ink)
                            Text(s.group,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=2.dp))
                        }
                        Text(s.dose,style=Paper.number.copy(fontSize=12.5.sp),color=Paper.muted)
                    }
                }
            }

            if(isToday && onEditToday!=null){
                Spacer(Modifier.height(14.dp))
                OutlineAction("前往「今日训练」继续打卡 ›",fillWidth=true,onClick=onEditToday)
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

    Column(Modifier.fillMaxWidth().padding(vertical=12.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            if(doneLift){
                Box(Modifier.size(7.dp).background(Paper.positive))
            } else {
                Box(Modifier.size(7.dp).border(1.dp,Paper.tick))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                e.region,
                style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.SemiBold),
                color=if(doneLift)Paper.primeInk else Paper.muted,
                modifier=Modifier.clip(Paper.corner).background(Paper.inset).padding(horizontal=6.dp,vertical=2.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                e.zh,
                style=Paper.title.copy(fontSize=18.sp,lineHeight=22.sp),
                color=if(doneLift)Paper.ink else Paper.muted,
                modifier=Modifier.weight(1f),
                maxLines=1,
                overflow=TextOverflow.Ellipsis
            )
            Text(
                "${kgText(liftVol)} kg",
                style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                color=if(doneLift)Paper.ink else Paper.tick
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.heightIn(min=48.dp).clickable{onOpenExercise(lift.fig)}.padding(horizontal=4.dp),
                contentAlignment=Alignment.Center
            ){
                Text("3D ›",style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start=15.dp,bottom=8.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Text(e.en,style=Paper.caption.copy(fontFamily=Paper.latin,fontSize=12.5.sp),color=Paper.muted,
                modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Text("目标 ${lift.goal} 次 · ${lift.completed}/${lift.sets.size} 组",
                style=Paper.micro,color=Paper.muted)
        }
        Column(
            Modifier.fillMaxWidth().padding(start=15.dp).clip(Paper.corner).background(Paper.elevated)
        ){
            lift.sets.forEachIndexed{i,s->
                if(i>0)Rule()
                val num=(i+1).toString().padStart(2,'0')
                val kgLabel=s.kg.ifBlank{"—"}
                val repsLabel=s.reps.ifBlank{"—"}
                Row(
                    Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=9.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Text("#$num",style=Paper.micro,color=Paper.tick,modifier=Modifier.width(34.dp))
                    Text(
                        "$kgLabel kg × $repsLabel 次",
                        style=Paper.number.copy(fontSize=13.sp),
                        color=if(s.done)Paper.ink else Paper.muted,
                        modifier=Modifier.weight(1f)
                    )
                    if(s.done && s.valid){
                        Text("${kgText(s.grams)} kg",style=Paper.number.copy(fontSize=12.sp),color=Paper.muted)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        if(s.done)"✓" else "未打卡",
                        style=Paper.caption.copy(fontSize=12.sp,fontWeight=if(s.done)FontWeight.SemiBold else FontWeight.Normal),
                        color=if(s.done)Paper.positive else Paper.tick
                    )
                }
            }
        }
        if(cue.isNotBlank()){
            Row(
                Modifier.fillMaxWidth().padding(start=15.dp,top=10.dp).height(IntrinsicSize.Min)
                    .background(Paper.inset,Paper.corner)
            ){
                Box(Modifier.width(2.5.dp).fillMaxHeight().background(Paper.positive))
                Text(
                    "个人口令 · $cue",
                    style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
                    color=Paper.ink,
                    modifier=Modifier.padding(horizontal=10.dp,vertical=7.dp)
                )
            }
        }
    }
}
