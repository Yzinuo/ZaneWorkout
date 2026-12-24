package com.zane.workout.featureworkout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Sheet(close:()->Unit,content:@Composable ColumnScope.()->Unit){
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        shape=Paper.card,containerColor=Paper.elevated,contentColor=Paper.ink,dragHandle={
            Box(Modifier.padding(vertical=12.dp).size(34.dp,2.5.dp).background(Paper.strong,Paper.corner))
        }){
        Column(Modifier.padding(horizontal=Paper.gutter).imePadding().navigationBarsPadding().padding(bottom=18.dp),content=content)
    }
}

@Composable fun Today(
    t:Training,
    d:Diary,
    onRestStart:()->Unit={},
    onRestClear:()->Unit={},
    open:(String,Boolean)->Unit
){
    val day=d.today
    val list=rememberLazyListState()
    val focus=LocalFocusManager.current
    val haptic=LocalHapticFeedback.current
    val scope=rememberCoroutineScope()
    var modal by rememberSaveable(d.date){mutableStateOf("")}
    var target by rememberSaveable(d.date){mutableStateOf("")}
    var selected by rememberSaveable(d.date){mutableStateOf("")}
    var draft by rememberSaveable(d.date){mutableStateOf<Session?>(null)}
    var editToday by rememberSaveable(d.date){mutableStateOf(false)}
    var showSource by remember(selected){mutableStateOf(false)}
    var ask by remember {mutableStateOf<String?>(null)}
    var commit by remember {mutableStateOf<()->Unit>({})}
    var jump by remember {mutableIntStateOf(-1)}
    var lastCheckedLiftId by rememberSaveable(d.date){mutableStateOf("")}
    val doneStretches=day.doneStretches
    val plans=t.plans
    val plan=plans.find{it.code==day.template}
    val totalSets=day.lifts.sumOf{it.workingTotal}
    val allWorkoutDone=day.lifts.isNotEmpty() && totalSets>0 && day.count==totalSets

    val regionGroups=remember(day.lifts,t.exercises){
        day.lifts.groupBy{t.exercises[it.fig]?.region.orEmpty()}.filterKeys{it.isNotEmpty()}
    }
    val plannedRegions=regionGroups.keys
    val doneRegions=remember(regionGroups){
        regionGroups.filterValues{listL->listL.isNotEmpty() && listL.all{it.allDone}}.keys
    }
    val activeRegions=remember(regionGroups,doneRegions){
        regionGroups.filter{(r,listL)->r !in doneRegions && listL.any{it.completed>0}}.keys
    }
    val spotlightLiftId=day.lifts.firstOrNull{it.workingTotal>0 && !it.allDone}?.id

    val animatedGrams by animateFloatAsState(
        targetValue=day.volume.toFloat(),
        animationSpec=spring(dampingRatio=0.9f,stiffness=280f),
        label="today_volume"
    )
    val volumeText=if(abs(animatedGrams-day.volume)<100f) kgText(day.volume)
        else kgText((animatedGrams/500f).toLong().coerceAtLeast(0L)*500L)
    val progressRatio by animateFloatAsState(
        targetValue=if(totalSets>0)day.count.toFloat()/totalSets else 0f,
        animationSpec=spring(dampingRatio=0.86f,stiffness=260f),
        label="today_progress"
    )

    fun close(){modal="";target="";selected="";draft=null}
    fun editPlan(session:Session,today:Boolean){
        focus.clearFocus()
        draft=session
        editToday=today
        modal="editor"
    }
    fun check(message:String,action:()->Unit){ask=message;commit=action}
    fun save(next:Session){focus.clearFocus();t.edit(next);close()}
    fun apply(next:Session){
        val action={
            if(next.template.isNotBlank())t.book.activePlan=next.template
            if(next.lifts.isEmpty())onRestClear()
            lastCheckedLiftId=""
            save(next)
            jump=0
        }
        if(day.lifts.isEmpty())action()
        else check("替换今日清单？现有 ${day.lifts.size} 个动作、${day.count} 组记录将被清除。",action)
    }
    fun pick(e:Exercise){
        val old=day.lifts.find{it.id==target}
        if(old==null){
            save(day.copy(lifts=day.lifts+Lift(e.fig)))
            jump=day.lifts.size+1
        }else{
            val action={save(day.change(old.replaceWith(e.fig)))}
            if(old.written)check("替换这个动作会清除它的组记录。要继续吗？",action) else action()
        }
    }
    fun moveLift(idx:Int,delta:Int){
        val latest=t.diary.value.days[day.date] ?: day
        val targetIdx=idx+delta
        if(idx !in latest.lifts.indices || targetIdx !in latest.lifts.indices)return
        val mutable=latest.lifts.toMutableList()
        val item=mutable.removeAt(idx)
        mutable.add(targetIdx,item)
        t.edit(latest.copy(lifts=mutable))
    }
    LaunchedEffect(jump){if(jump>=0){list.scrollToItem(jump);jump=-1}}
    val matches=remember(day.lifts.map{it.fig to it.completed},t.book.sex){t.recommend(day,t.book.sex)}
    val preferredCode=t.book.activePlan.ifBlank{d.history.firstOrNull{it.template.isNotBlank()}?.template.orEmpty()}
    val preferredPlan=plans.find{it.code==preferredCode}
    val yest=remember(d.date,d.days){
        val hour=java.time.LocalTime.now().hour
        val prevDate=runCatching{LocalDate.parse(d.date).minusDays(1).toString()}.getOrNull()
        if(hour in 0..4 && prevDate!=null){
            val sess=d.days[prevDate]
            if(sess!=null && sess.lifts.isNotEmpty() && sess.count<sess.lifts.sumOf{it.workingTotal}) sess else null
        } else null
    }

    LazyColumn(state=list,modifier=Modifier.fillMaxSize().padding(horizontal=Paper.gutter),contentPadding=PaddingValues(bottom=44.dp)){
        item(key="heading"){
            val date=LocalDate.parse(day.date)
            val week="周"+"一二三四五六日"[date.dayOfWeek.value-1]
            val eyebrow=if(plan!=null && day.lifts.isNotEmpty())
                "${date.monthValue}/${date.dayOfMonth} $week · ${plan.name}"
                else "${date.monthValue}/${date.dayOfMonth} $week"
            Spacer(Modifier.height(10.dp))
            Text(eyebrow,style=Paper.micro,color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(day.lifts.isEmpty()){
                Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("今日训练",style=Paper.display,modifier=Modifier.weight(1f))
                    OutlineAction("＋ 添加动作"){modal="pick"}
                }
                Rule(true)
            } else {
                Row(Modifier.fillMaxWidth().padding(top=2.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(plan!=null)"D${day.ordinal+1}  ${day.title}" else "自由训练",
                        style=Paper.display.copy(fontSize=if(day.title.length>9)19.sp else 23.sp,lineHeight=26.sp),
                        modifier=Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                    Spacer(Modifier.width(10.dp))
                    QuietAction("换课表",modifier=Modifier.widthIn(min=48.dp)){modal="plans"}
                    Spacer(Modifier.width(8.dp))
                    OutlineAction("调整计划"){
                        editPlan(if(plan==null || day.ordinal !in plan.days.indices)day.copy(template="") else day,true)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,
                            horizontalArrangement=Arrangement.SpaceBetween){
                            Row(Modifier.alignByBaseline()){
                                Text(volumeText,style=Paper.heroStat,color=Paper.ink,modifier=Modifier.alignByBaseline())
                                Text(" kg",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                            }
                            Row(Modifier.alignByBaseline()){
                                Text("${day.count}",style=Paper.heroStat.copy(fontSize=22.sp,lineHeight=26.sp),
                                    color=if(day.count>0)Paper.positive else Paper.ink,modifier=Modifier.alignByBaseline())
                                Text(" / $totalSets 组",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Canvas(Modifier.fillMaxWidth().height(3.dp)){
                            drawRect(Paper.rule)
                            if(totalSets>0)drawRect(Paper.positive,size=size.copy(width=size.width*progressRatio.coerceIn(0f,1f)))
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    VesaliusBodyMap(
                        planned=plannedRegions,
                        active=activeRegions,
                        done=doneRegions,
                        modifier=Modifier.height(74.dp)
                    )
                }
                Rule(true)
                AnimatedVisibility(
                    visible=allWorkoutDone,
                    enter=expandVertically()+fadeIn(),
                    exit=shrinkVertically()+fadeOut()
                ){
                    Column(Modifier.fillMaxWidth().padding(top=14.dp,bottom=4.dp)){
                        Column(Modifier.fillMaxWidth().border(1.dp,Paper.strong,Paper.corner)
                            .padding(3.dp).border(1.dp,Paper.rule,Paper.corner)
                            .background(Paper.elevated).padding(horizontal=16.dp,vertical=14.dp)){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                VesaliusBodyMap(
                                    planned=plannedRegions,
                                    active=emptySet(),
                                    done=plannedRegions,
                                    modifier=Modifier.height(64.dp)
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)){
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Text("完训",style=Paper.display.copy(fontSize=24.sp),color=Paper.positive)
                                        Spacer(Modifier.width(8.dp))
                                        Box(Modifier.size(20.dp).background(Paper.prime,androidx.compose.foundation.shape.CircleShape),
                                            contentAlignment=Alignment.Center){
                                            Canvas(Modifier.size(10.dp)){
                                                val sw=1.8.dp.toPx()
                                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.12f,size.height*.52f),Offset(size.width*.42f,size.height*.82f),sw,StrokeCap.Round)
                                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.42f,size.height*.82f),Offset(size.width*.88f,size.height*.2f),sw,StrokeCap.Round)
                                            }
                                        }
                                    }
                                    Text("${date.year} · ${date.monthValue.toString().padStart(2,'0')} · ${date.dayOfMonth.toString().padStart(2,'0')}",
                                        fontFamily=Paper.latin,fontSize=15.sp,color=Paper.muted,
                                        modifier=Modifier.padding(top=2.dp))
                                    Text("${kgText(day.volume)} kg · $totalSets 组",
                                        style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                                        color=Paper.ink,modifier=Modifier.padding(top=4.dp))
                                }
                                if(matches.isNotEmpty()){
                                    QuietAction("拉伸 ↓",color=Paper.positive,align=Alignment.CenterEnd){
                                        scope.launch{list.animateScrollToItem(day.lifts.size+1)}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if(day.lifts.isEmpty()){
            if(yest!=null){
                item(key="midnight_guard"){
                    val yTotal=yest.lifts.sumOf{it.workingTotal}
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth().clip(Paper.corner).background(Paper.tint)
                        .border(1.dp,Paper.positive.copy(alpha=.45f),Paper.corner)
                        .clickable{t.refreshDate(yest.date)}
                        .padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text("昨晚未完训练 · ${yest.title}",style=Paper.label.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                            Text("${yest.count} / $yTotal 组",style=Paper.micro,color=Paper.positive,modifier=Modifier.padding(top=2.dp))
                        }
                        Text("继续昨晚 ›",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                    }
                }
            }
            if(preferredPlan!=null){
                item(key="recommended_plan"){
                    val nextIdx=d.next(preferredPlan)
                    val nextDay=preferredPlan.days[nextIdx]
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.fillMaxWidth().clip(Paper.card).background(Paper.elevated)
                        .border(1.dp,Paper.strong,Paper.card).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.positive))
                            Spacer(Modifier.width(6.dp))
                            Text("今日推荐 · ${preferredPlan.name}",style=Paper.caption,color=Paper.positive,
                                modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("D${nextIdx+1}",style=Paper.micro,color=Paper.muted)
                        }
                        Text(nextDay.title,style=Paper.title.copy(fontSize=22.sp))
                        Text(nextDay.items.joinToString(" / "){t.exercises.getValue(it.fig).zh},
                            style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),color=Paper.muted,
                            maxLines=2,overflow=TextOverflow.Ellipsis)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            PrimaryAction("开始今日 · ${nextDay.items.size} 项",Modifier.weight(1f)){
                                apply(preferredPlan.applyTo(d.date,nextIdx))
                            }
                            OutlineAction("调整课表"){selected=preferredPlan.code;modal="plans"}
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("其他课表",style=Paper.caption,color=Paper.muted)
                    }
                    Rule()
                }
            }
            val otherPlans=if(preferredPlan!=null)plans.filterNot{it.code==preferredPlan.code} else plans
            items(otherPlans,key={it.code}){p->PlanRow(p,d){selected=p.code;modal="plans"}}
        }
        itemsIndexed(day.lifts,key={_,it->it.id}){idx,lift->
            val e=t.exercises.getValue(lift.fig)
            val reference=remember(lift.fig,d.date){d.last(lift.fig)}
            LiftBlock(
                e=e,
                lift=lift,
                note=d.notes[e.fig],
                previous=reference,
                isSpotlightLift=lift.id==spotlightLiftId,
                collapseSignal=lastCheckedLiftId.isNotEmpty() && lastCheckedLiftId!=lift.id && lift.allDone,
                change={transform->
                    val latest=t.diary.value.days[day.date]?:day
                    latest.lifts.find{it.id==lift.id}?.let { t.edit(latest.change(transform(it))) }
                },
                view={focus.clearFocus();open(e.fig,it)},
                warmup={focus.clearFocus();target=lift.id;modal="warmup"},
                replace={target=lift.id;modal="pick"},
                delete={check("移除「${e.zh}」及其组记录？"){
                    val latest=t.diary.value.days[day.date]?:day
                    save(latest.copy(lifts=latest.lifts.filterNot{it.id==lift.id}))
                }},
                removeSet={sIdx->
                    val action={
                        val latest=t.diary.value.days[day.date]?:day
                        latest.lifts.find{it.id==lift.id}?.let{ cur->
                            if(cur.sets.size>1 && sIdx in cur.sets.indices)
                                t.edit(latest.change(cur.copy(sets=cur.sets.filterIndexed{i,_->i!=sIdx})))
                        }
                        Unit
                    }
                    if(lift.sets.getOrNull(sIdx)!=null && lift.sets[sIdx]!=SetLine())check("删除第 ${sIdx+1} 组及其数值？",action) else action()
                },
                onMoveUp=if(idx>0) ({moveLift(idx,-1)}) else null,
                onMoveDown=if(idx<day.lifts.lastIndex) ({moveLift(idx,1)}) else null,
                onSetChecked={
                    lastCheckedLiftId=lift.id
                    val latest=t.diary.value.days[day.date]?:day
                    val latTotal=latest.lifts.sumOf{it.workingTotal}
                    if(latTotal>0 && latest.count==latTotal)onRestClear() else onRestStart()
                }
            )
        }
        if(day.lifts.isNotEmpty()){
            item(key="add"){
                Row(Modifier.padding(top=16.dp,bottom=20.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    OutlineAction("＋ 添加动作"){modal="pick"}
                    Spacer(Modifier.weight(1f))
                    QuietAction("清空今日",align=Alignment.CenterEnd){apply(Session(d.date))}
                }
                Rule(true)
                Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("今日拉伸",style=Paper.title,modifier=Modifier.weight(1f))
                    Text("${doneStretches.count{id->matches.any{it.id==id}}} / ${matches.size}",style=Paper.micro,color=Paper.muted)
                }
            }
            items(matches,key={it.id}){s->
                val isDone=s.id in doneStretches
                Rule()
                Row(Modifier.fillMaxWidth().background(if(isDone)Paper.tint else Color.Transparent)
                    .clickable {selected=s.id;modal="stretch"}.padding(top=10.dp,bottom=10.dp,start=2.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(s.title,style=Paper.subtitle,color=if(isDone)Paper.muted else Paper.ink)
                        Text(s.group,style=Paper.caption.copy(fontSize=12.5.sp),color=Paper.positive,
                            modifier=Modifier.padding(top=2.dp))
                    }
                    Text(s.dose,style=Paper.number.copy(fontSize=13.sp),color=Paper.muted)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(48.dp).clickable{
                        t.toggleStretch(day.date,s.id)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }.semantics{contentDescription=s.title+"完成";role=Role.Checkbox},
                        contentAlignment=Alignment.CenterEnd){
                        Canvas(Modifier.size(22.dp).background(if(isDone)Paper.positive else Paper.elevated,Paper.corner)
                            .border(1.dp,if(isDone)Paper.positive else Paper.strong,Paper.corner)){
                            if(isDone){
                                val sw=2.dp.toPx()
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.2f,size.height*.51f),Offset(size.width*.44f,size.height*.74f),sw,StrokeCap.Round)
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.44f,size.height*.74f),Offset(size.width*.81f,size.height*.26f),sw,StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
    }
    when(modal){
        "warmup"->day.lifts.find{it.id==target}?.let{lift->
            Sheet(::close){
                WarmupGuide(t.exercises.getValue(lift.fig),t.book.sex,view={
                    close();open(lift.fig,false)
                },add={
                    val latest=t.diary.value.today
                    latest.lifts.find{it.id==lift.id}?.let{save(latest.change(it.insertWarmup()))}
                })
            }
        }
        "editor"->draft?.let{current->
            val index=current.ordinal
            val original=t.originalPlans.find{it.code==current.template && index in it.days.indices}
            fun cancel(){if(editToday)close() else {draft=null;modal="plans"}}
            Sheet(::cancel){
                PlanEditor(current,t.exercises,editToday,
                    !editToday && (current.template to index) in d.customDays,
                    change={draft=it},pick={target=it;modal="draftPick"},reset={
                        check("恢复 D${index+1} 的原始安排？今天和历史记录不变。"){
                            t.resetPlanDay(current.template,index);cancel()
                        }
                    },commit={keep->
                        val lost=day.lifts.filter { old-> old.written && current.lifts.none{
                            it.id==old.id && it.fig==old.fig && it.sets.containsAll(old.sets.filter{line->line.done || line.kg.isNotBlank() || line.reps.isNotBlank()})
                        }}
                        val action={
                            if(keep && original!=null)t.savePlanDay(current)
                            if(editToday)save(current) else cancel()
                        }
                        if(editToday && lost.isNotEmpty())
                            check("保存后将清除${lost.joinToString("、"){t.exercises.getValue(it.fig).zh}}的已填记录。确认保存？",action)
                        else action()
                    },close=::cancel)
            }
        }
        "draftPick"->draft?.let{current->
            Sheet({modal="editor"}){
                val old=current.lifts.find{it.id==target}
                Picker(t,old?.fig,current.lifts.map{it.fig}.toSet(),activeLabel="已在计划"){e->
                    draft=if(old==null)current.copy(lifts=current.lifts+Lift(e.fig)) else current.change(old.replaceWith(e.fig))
                    modal="editor"
                }
            }
        }
        "plans"->Sheet(::close){
            val p=plans.find{it.code==selected}
            if(p==null){
                Row(Modifier.fillMaxWidth().padding(bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("周期课表",style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction("空白日",align=Alignment.CenterEnd){apply(Session(d.date))}
                }
                Rule()
                LazyColumn { items(plans){x->PlanRow(x,d){selected=x.code}} }
            }else{
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(p.name,style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction(if(showSource)"收起" else "出处",color=Paper.muted,align=Alignment.CenterEnd){showSource=!showSource}
                    Spacer(Modifier.width(20.dp))
                    QuietAction("‹ 全部",color=Paper.ink,align=Alignment.CenterEnd){selected=""}
                }
                if(showSource){
                    Text(p.source,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(bottom=8.dp))
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn {
                    itemsIndexed(p.days){i,x->
                        val rec=i==d.next(p)
                        Rule()
                        Column(Modifier.fillMaxWidth().background(if(rec)Paper.tint else Color.Transparent)
                            .clickable{apply(p.applyTo(d.date,i))}.padding(horizontal=if(rec)8.dp else 0.dp,vertical=14.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Row(Modifier.width(34.dp),verticalAlignment=Alignment.CenterVertically){
                                    if(rec){
                                        Box(Modifier.size(5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.positive))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text("D${i+1}",style=Paper.micro,color=if(rec)Paper.positive else Paper.muted)
                                }
                                Text(x.title,style=Paper.label,modifier=Modifier.weight(1f))
                                Text(if((p.code to i) in d.customDays)"已调整" else "${x.items.size} 项",
                                    style=Paper.micro,color=if(rec)Paper.positive else Paper.muted)
                                Spacer(Modifier.width(8.dp))
                                OutlineAction("编辑"){editPlan(p.applyTo(d.date,i),false)}
                            }
                            Text(x.items.joinToString(" / "){t.exercises.getValue(it.fig).zh.toCharArray().joinToString("\u2060")},
                                style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.muted,
                                modifier=Modifier.padding(start=34.dp,top=4.dp))
                            if(showSource)x.items.forEach{item->
                                Text(item.source,style=Paper.caption,color=Paper.muted,
                                    modifier=Modifier.padding(start=34.dp,top=8.dp))
                            }
                        }
                    }
                }
            }
        }
        "pick"->Sheet(::close){
            Picker(t,day.lifts.find{it.id==target}?.fig,day.lifts.map{it.fig}.toSet(),pick=::pick)
        }
        "stretch"->Sheet(::close){
            val cur=t.stretches.first{it.id==selected}
            val curIdx=matches.indexOfFirst{it.id==cur.id}
            val nextItem=if(curIdx>=0){
                matches.drop(curIdx+1).firstOrNull{it.id !in doneStretches}
                    ?: matches.take(curIdx).firstOrNull{it.id !in doneStretches}
            } else null
            StretchDetail(
                t=t,
                start=cur,
                done=cur.id in doneStretches,
                onToggleDone={t.toggleStretch(day.date,cur.id)},
                onNext={
                    if(nextItem!=null) selected=nextItem.id else close()
                },
                nextLabel=if(nextItem!=null)"下一项 ›" else "完成"
            )
        }
    }
    ask?.let { msg->
        androidx.compose.ui.window.Dialog(onDismissRequest={ask=null}){
            Column(Modifier.background(Paper.elevated,Paper.card).border(1.dp,Paper.strong,Paper.card).padding(20.dp)){
                Text(msg,style=Paper.label)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",align=Alignment.CenterEnd){ask=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("确认"){ask=null;commit()}
                }
            }
        }
    }
}

@Composable private fun PlanRow(p:Plan,d:Diary,choose:()->Unit){
    val next=d.next(p)
    Row(Modifier.fillMaxWidth().clickable(onClick=choose).padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.width(38.dp).alignByBaseline()){
            Text("${p.days.size}",style=Paper.number.copy(fontSize=22.sp),color=Paper.ink,modifier=Modifier.alignByBaseline())
            Text("天",style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(start=2.dp).alignByBaseline())
        }
        Column(Modifier.weight(1f).padding(horizontal=10.dp)){
            Text(p.name,style=Paper.subtitle)
            Text("D${next+1}  "+p.days[next].title,style=Paper.caption,color=Paper.muted,
                modifier=Modifier.padding(top=2.dp))
        }
        Text("›",style=Paper.title,color=Paper.tick)
    }
    Rule()
}

@Composable private fun Picker(t:Training,fig:String?,activeFigs:Set<String>,activeLabel:String="已在今日",pick:(Exercise)->Unit){
    var q by rememberSaveable{mutableStateOf("")}
    val index=remember{AtlasIndex(t.catalog)}
    val recommended=remember(fig){fig?.let(t::substitutes).orEmpty()}
    val plateLookup=LocalPlate.current
    Text(if(fig==null)"添加动作" else "替换 · "+t.exercises.getValue(fig).zh,style=Paper.title)
    BasicTextField(q,{q=it},singleLine=true,modifier=Modifier.fillMaxWidth().padding(vertical=12.dp)
        .background(Paper.inset,Paper.corner).border(1.dp,Paper.rule,Paper.corner).heightIn(min=48.dp).padding(horizontal=12.dp,vertical=12.dp)
        .semantics{contentDescription="搜索训练动作"},textStyle=Paper.label.copy(color=Paper.ink),
        cursorBrush=SolidColor(Paper.action),
        decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){
            if(q.isEmpty())Text("搜动作、部位或器械",style=Paper.label,color=Paper.muted)
            inner()
        }})
    val hits=remember(q){index.search(q).filter{it.kind!=Match.RISK && it.kind!=Match.ISSUE}.map{it.exercise}.filter{it.fig!=fig}}
    val sameRegion=if(recommended.isEmpty() && fig!=null)
        hits.filter{it.region==t.exercises.getValue(fig).region}.sortedByDescending{
            it.zh.takeLast(2)==t.exercises.getValue(fig).zh.takeLast(2)
        } else emptyList()
    val top=if(q.isBlank())recommended.ifEmpty{sameRegion} else emptyList()
    val reason=if(recommended.isEmpty())"同部位备选" else "相同主练肌群"
    if(redFlag(q))Text(STOP,color=Paper.warning,style=Paper.label) else LazyColumn(Modifier.heightIn(max=440.dp)){
        if(hits.isEmpty())item{Text("没有匹配的动作",style=Paper.label,color=Paper.muted,modifier=Modifier.padding(vertical=12.dp))}
        for((name,options) in listOf(reason to top,"全部动作" to hits-top.toSet())){
            if(options.isEmpty())continue
            item{Text(name,style=Paper.caption,color=Paper.action,modifier=Modifier.padding(top=10.dp,bottom=6.dp))}
            items(options){e->
                val plate=plateLookup(e.fig)
                val alreadyIn=e.fig in activeFigs
                Rule()
                Row(Modifier.fillMaxWidth().clickable{pick(e)}.heightIn(min=56.dp).padding(vertical=6.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    if(plate!=0){
                        Image(painterResource(plate),null,Modifier.size(40.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)){
                        Text(e.zh,style=Paper.label,color=Paper.ink,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(e.region+" · "+e.equipment,style=Paper.caption,color=Paper.muted)
                    }
                    if(alreadyIn){
                        Text(activeLabel,style=Paper.caption.copy(fontSize=11.sp),color=Paper.positive,
                            modifier=Modifier.background(Paper.tint,Paper.corner).padding(horizontal=7.dp,vertical=3.dp))
                    }
                }
            }
        }
    }
}
