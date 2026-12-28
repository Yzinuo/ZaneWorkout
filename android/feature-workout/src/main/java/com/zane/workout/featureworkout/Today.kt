package com.zane.workout.featureworkout

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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

private val ThumbDarkFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToScale(0.78f, 0.75f, 0.72f, 1f)
})

internal fun allStretchesCompleted(matchIds:List<String>, doneIds:Set<String>):Boolean =
    matchIds.isNotEmpty() && matchIds.all { it in doneIds }

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Sheet(close:()->Unit, content:@Composable ColumnScope.()->Unit){
    ModalBottomSheet(
        onDismissRequest=close,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        shape=Paper.sheet,
        containerColor=Paper.elevated,
        contentColor=Paper.ink,
        dragHandle={
            Box(Modifier.padding(vertical=12.dp).size(38.dp, 4.dp).clip(CircleShape).background(Paper.strong))
        }
    ){
        Column(
            Modifier.padding(horizontal=Paper.gutter).imePadding().navigationBarsPadding().padding(bottom=20.dp),
            content=content
        )
    }
}

@Composable fun Today(
    t:Training,
    d:Diary,
    restElapsed:Int=0,
    restTargetSec:Int=90,
    restRunning:Boolean=false,
    onCycleRestTarget:()->Unit={},
    onRestStart:()->Unit={},
    onRestClear:()->Unit={},
    onInlineRestVisible:(Boolean)->Unit={},
    open:(String,Boolean)->Unit
){
    val day=d.today
    val list=rememberLazyListState()
    val focus=LocalFocusManager.current
    val haptic=LocalHapticFeedback.current
    val scope=rememberCoroutineScope()
    val plateLookup=LocalPlate.current
    val coach=LocalCoach.current
    val aiPlans by t.aiPlans.collectAsState()
    var planSheetTab by rememberSaveable{mutableIntStateOf(0)}
    var modal by rememberSaveable(d.date){mutableStateOf("")}
    var target by rememberSaveable(d.date){mutableStateOf("")}
    var selected by rememberSaveable(d.date){mutableStateOf("")}
    var draft by rememberSaveable(d.date){mutableStateOf<Session?>(null)}
    var editToday by rememberSaveable(d.date){mutableStateOf(false)}
    var showSource by remember(selected){mutableStateOf(false)}
    var ask by remember {mutableStateOf<String?>(null)}
    var commit by remember {mutableStateOf<()->Unit>({})}
    var jump by remember {mutableIntStateOf(-1)}
    var focusedLiftId by rememberSaveable(d.date){mutableStateOf<String?>(null)}

    val focusedLift=day.lifts.find{it.id==focusedLiftId}
    LaunchedEffect(focusedLift!=null){
        onInlineRestVisible(focusedLift!=null)
    }
    DisposableEffect(Unit){
        onDispose{ onInlineRestVisible(false) }
    }

    val doneStretches=day.doneStretches
    val plans=t.plans
    val plan=plans.find{it.code==day.template}
    val totalSets=day.lifts.sumOf{it.workingTotal}
    val allWorkoutDone=day.lifts.isNotEmpty() && totalSets>0 && day.count==totalSets

    val canonicalOrder=listOf("胸","背","肩","腿","臀","手臂","核心")
    val regionGroups=remember(day.lifts,t.exercises){
        day.lifts.groupBy{t.exercises[it.fig]?.region.orEmpty()}.filterKeys{it.isNotEmpty()}
    }
    val plannedRegions=regionGroups.keys.sortedBy{canonicalOrder.indexOf(it).let{i->if(i<0)99 else i}}
    val doneRegions=remember(regionGroups){
        regionGroups.filterValues{listL->listL.isNotEmpty() && listL.all{it.allDone}}.keys
    }
    val activeRegions=remember(regionGroups,doneRegions){
        regionGroups.filter{(r,listL)->r !in doneRegions && listL.any{it.completed>0}}.keys
    }
    val spotlightLiftId=day.lifts.firstOrNull{it.workingTotal>0 && !it.allDone}?.id
    val volumeText=kgText(day.volume)
    val progressRatio=if(totalSets>0)(day.count.toFloat()/totalSets).coerceIn(0f,1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue=progressRatio,
        animationSpec=spring(dampingRatio=0.86f,stiffness=380f),
        label="today_progress"
    )
    var stretchesExpandedAfterDone by rememberSaveable(d.date){mutableStateOf(false)}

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
            focusedLiftId=null
            save(next)
            jump=0
        }
        if(day.lifts.isEmpty())action()
        else check("替换今日清单？现有 ${day.lifts.size} 个动作、${day.count} 组记录将被清除。",action)
    }
    fun pick(e:Exercise){
        val old=day.lifts.find{it.id==target}
        if(old==null){
            val created=Lift(e.fig)
            save(day.copy(lifts=day.lifts+created))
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

    val allStretchesDone=allStretchesCompleted(matches.map{it.id},doneStretches)

    AnimatedContent(
        targetState=focusedLift!=null,
        modifier=Modifier.fillMaxSize(),
        transitionSpec={
            if(targetState){
                (slideInHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){it/5}+fadeIn()) togetherWith
                    (slideOutHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){-it/6}+fadeOut())
            } else {
                (slideInHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){-it/5}+fadeIn()) togetherWith
                    (slideOutHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){it/6}+fadeOut())
            }
        },
        label="today_focus_switch"
    ){ inFocus ->
    val activeLift=if(inFocus) focusedLift else null
    if(activeLift!=null){
        val fIdx=day.lifts.indexOfFirst{it.id==activeLift.id}
        val fe=t.exercises.getValue(activeLift.fig)
        val reference=remember(activeLift.fig,d.date){d.last(activeLift.fig)}
        val nextPending=day.lifts.firstOrNull{it.id!=activeLift.id && it.workingTotal>0 && !it.allDone}
        val nextPendingName=nextPending?.let{t.exercises[it.fig]?.zh}
        BackHandler{focusedLiftId=null}
        LiftFocus(
            e=fe,
            lift=activeLift,
            note=d.notes[fe.fig],
            previous=reference,
            restElapsed=restElapsed,
            restTargetSec=restTargetSec,
            restRunning=restRunning,
            onCycleRestTarget=onCycleRestTarget,
            onResetRest=onRestStart,
            onBack={focus.clearFocus();focusedLiftId=null},
            change={transform->
                val latest=t.diary.value.days[day.date]?:day
                latest.lifts.find{it.id==activeLift.id}?.let { t.edit(latest.change(transform(it))) }
            },
            view={focus.clearFocus();open(fe.fig,it)},
            replace={target=activeLift.id;modal="pick"},
            delete={check("移除「${fe.zh}」及其组记录？"){
                val latest=t.diary.value.days[day.date]?:day
                focusedLiftId=null
                save(latest.copy(lifts=latest.lifts.filterNot{it.id==activeLift.id}))
            }},
            removeSet={sIdx->
                val action={
                    val latest=t.diary.value.days[day.date]?:day
                    latest.lifts.find{it.id==activeLift.id}?.let{ cur->
                        if(cur.sets.size>1 && sIdx in cur.sets.indices)
                            t.edit(latest.change(cur.copy(sets=cur.sets.filterIndexed{i,_->i!=sIdx})))
                    }
                    Unit
                }
                if(activeLift.sets.getOrNull(sIdx)!=null && activeLift.sets[sIdx]!=SetLine())
                    check("删除第 ${sIdx+1} 组及其数值？",action) else action()
            },
            onMoveUp=if(fIdx>0) ({moveLift(fIdx,-1)}) else null,
            onMoveDown=if(fIdx in 0 until day.lifts.lastIndex) ({moveLift(fIdx,1)}) else null,
            onSetChecked={
                val latest=t.diary.value.days[day.date]?:day
                val latTotal=latest.lifts.sumOf{it.workingTotal}
                if(latTotal>0 && latest.count==latTotal)onRestClear() else onRestStart()
            },
            nextPendingLiftId=nextPending?.id,
            nextPendingLiftName=nextPendingName,
            onGoNext={nextId->
                focus.clearFocus()
                focusedLiftId=nextId
            }
        )
    } else {
        Box(Modifier.fillMaxSize()){
        LazyColumn(
            state=list,
            modifier=Modifier.fillMaxSize().padding(horizontal=Paper.gutter),
            contentPadding=PaddingValues(top=12.dp, bottom=52.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)
        ){
            item(key="heading"){
                val date=LocalDate.parse(day.date)
                val week="周"+"一二三四五六日"[date.dayOfWeek.value-1]
                val eyebrow=if(plan!=null && day.lifts.isNotEmpty())
                    "${date.monthValue}/${date.dayOfMonth} $week · ${plan.name}"
                    else "${date.monthValue}/${date.dayOfMonth} $week"
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(eyebrow,style=Paper.eyebrow,color=Paper.tertiary,maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(day.lifts.isEmpty()){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text("今日训练",style=Paper.display,modifier=Modifier.weight(1f))
                            OutlineAction("＋ 添加动作"){modal="pick"}
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(
                                if(plan!=null)"D${day.ordinal+1} ${day.title}" else "自由训练",
                                style=Paper.display.copy(fontSize=if(day.title.length>8)21.sp else 25.sp),
                                modifier=Modifier.weight(1f),
                                maxLines=2,
                                overflow=TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlineAction("换课表"){modal="plans"}
                            Spacer(Modifier.width(6.dp))
                            OutlineAction("调整"){
                                editPlan(if(plan==null || day.ordinal !in plan.days.indices)day.copy(template="") else day,true)
                            }
                        }
                    }
                }
            }

            if(day.lifts.isNotEmpty()){
                item(key="summary_card"){
                    StudioCard(modifier=Modifier.fillMaxWidth()){
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.SpaceBetween
                        ){
                            Row(Modifier.alignByBaseline()){
                                Text(volumeText,style=Paper.heroStat,color=Paper.ink,modifier=Modifier.alignByBaseline())
                                Text(" kg",style=Paper.micro,color=Paper.tertiary,modifier=Modifier.alignByBaseline())
                            }
                            Box(
                                Modifier.clip(Paper.pill)
                                    .background(if(day.count>0) Paper.tint else Paper.inset)
                                    .padding(horizontal=12.dp,vertical=6.dp)
                            ){
                                Text(
                                    "${day.count} / $totalSets 组",
                                    style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                                    color=if(day.count>0) Paper.positive else Paper.muted
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth().height(7.dp).clip(Paper.pill).background(Paper.inset)){
                            Box(
                                Modifier.fillMaxWidth(animatedProgress)
                                    .fillMaxHeight()
                                    .clip(Paper.pill)
                                    .background(if(allWorkoutDone) Paper.positive else Paper.chartLine)
                            )
                        }
                        if(plannedRegions.isNotEmpty()){
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement=Arrangement.spacedBy(8.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                plannedRegions.forEach{ region->
                                    val isDone=region in doneRegions
                                    val isActive=region in activeRegions
                                    val dotColor=when{
                                        isDone -> Paper.positive
                                        isActive -> Paper.prime
                                        else -> Paper.tick
                                    }
                                    Row(
                                        Modifier.clip(Paper.pill)
                                            .background(if(isDone) Paper.tint else Paper.inset)
                                            .padding(horizontal=10.dp,vertical=4.dp),
                                        verticalAlignment=Alignment.CenterVertically
                                    ){
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            region,
                                            style=Paper.caption.copy(
                                                fontSize=12.sp,
                                                fontWeight=if(isDone || isActive) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color=if(isDone) Paper.positive else if(isActive) Paper.ink else Paper.muted
                                        )
                                    }
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible=allWorkoutDone,
                        enter=expandVertically()+fadeIn(),
                        exit=shrinkVertically()+fadeOut()
                    ){
                        StudioCard(
                            modifier=Modifier.fillMaxWidth().padding(top=12.dp),
                            containerColor=Paper.tint,
                            elevation=0.dp
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).background(Paper.positive),
                                    contentAlignment=Alignment.Center
                                ){
                                    Canvas(Modifier.size(16.dp)){
                                        val sw=2.4.dp.toPx()
                                        drawLine(Color.White,Offset(size.width*.14f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                                        drawLine(Color.White,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)){
                                    Text("今日完训",style=Paper.subtitle,color=Paper.positive)
                                    Text(
                                        "${kgText(day.volume)} kg · $totalSets 组",
                                        style=Paper.number.copy(fontSize=12.5.sp),
                                        color=Paper.muted,
                                        modifier=Modifier.padding(top=1.dp)
                                    )
                                }
                                if(matches.isNotEmpty()){
                                    OutlineAction("去拉伸 ↓",selected=true,activeColor=Paper.positive){
                                        scope.launch{list.animateScrollToItem(day.lifts.size+2)}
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
                        StudioCard(
                            modifier=Modifier.fillMaxWidth(),
                            containerColor=Paper.tint,
                            elevation=0.dp,
                            onClick={t.refreshDate(yest.date)}
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    Text("昨晚未完训练 · ${yest.title}",style=Paper.subtitle,color=Paper.ink)
                                    Text("${yest.count} / $yTotal 组",style=Paper.micro,color=Paper.positive,modifier=Modifier.padding(top=3.dp))
                                }
                                Text("继续 ›",style=Paper.actionLabel,color=Paper.positive)
                            }
                        }
                    }
                }
                if(preferredPlan!=null){
                    item(key="recommended_plan"){
                        val nextIdx=d.next(preferredPlan)
                        val nextDay=preferredPlan.days[nextIdx]
                        StudioCard(modifier=Modifier.fillMaxWidth()){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Paper.positive))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "今日推荐 · ${preferredPlan.name}",
                                    style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                    color=Paper.positive,
                                    modifier=Modifier.weight(1f),
                                    maxLines=1,
                                    overflow=TextOverflow.Ellipsis
                                )
                                Box(
                                    Modifier.clip(Paper.pill).background(Paper.inset)
                                        .padding(horizontal=9.dp,vertical=3.dp)
                                ){
                                    Text("D${nextIdx+1}",style=Paper.micro,color=Paper.muted)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(nextDay.title,style=Paper.display.copy(fontSize=22.sp))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                nextDay.items.joinToString(" / "){t.exercises.getValue(it.fig).zh},
                                style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),
                                color=Paper.muted,
                                maxLines=2,
                                overflow=TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                PrimaryAction("开始今日 · ${nextDay.items.size} 项",Modifier.weight(1f)){
                                    apply(preferredPlan.applyTo(d.date,nextIdx))
                                }
                                OutlineAction("换课表"){selected=preferredPlan.code;modal="plans"}
                            }
                        }
                    }
                }
                item(key="ai_plan_card"){
                    StudioCard(
                        modifier=Modifier.fillMaxWidth(),
                        containerColor=if(preferredPlan!=null) Paper.inset else Paper.elevated,
                        elevation=if(preferredPlan!=null || Paper.dark) 0.dp else 10.dp,
                        contentPadding=PaddingValues(horizontal=18.dp,vertical=16.dp),
                        onClick={coach("plan")}
                    ){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Paper.chartLine))
                                    Spacer(Modifier.width(7.dp))
                                    Text("AI 定制计划",style=Paper.subtitle,color=Paper.ink)
                                }
                                Text(
                                    "增力 · 增肌 · 破瓶颈 · 智能配重",
                                    style=Paper.caption,
                                    color=Paper.muted
                                )
                            }
                            Text("定制 ›",style=Paper.actionLabel.copy(fontSize=13.5.sp),color=Paper.positive)
                        }
                    }
                }
                val otherPlans=if(preferredPlan!=null)plans.filterNot{it.code==preferredPlan.code} else plans
                if(otherPlans.isNotEmpty()){
                    item(key="other_plans_group"){
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                            SectionEyebrow("经典课表",modifier=Modifier.padding(top=6.dp))
                            StudioCard(
                                modifier=Modifier.fillMaxWidth(),
                                contentPadding=PaddingValues(horizontal=16.dp,vertical=4.dp)
                            ){
                                otherPlans.forEachIndexed{idx,p->
                                    if(idx>0) Rule()
                                    val next=d.next(p)
                                    Row(
                                        Modifier.fillMaxWidth().clickable{selected=p.code;modal="plans"}.padding(vertical=12.dp),
                                        verticalAlignment=Alignment.CenterVertically
                                    ){
                                        Box(
                                            Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Paper.canvas),
                                            contentAlignment=Alignment.Center
                                        ){
                                            Row{
                                                Text("${p.days.size}",style=Paper.number.copy(fontSize=16.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink,modifier=Modifier.alignByBaseline())
                                                Text("天",style=Paper.caption.copy(fontSize=10.sp),color=Paper.muted,modifier=Modifier.alignByBaseline())
                                            }
                                        }
                                        Column(Modifier.weight(1f).padding(horizontal=12.dp)){
                                            Text(p.name,style=Paper.subtitle.copy(fontSize=15.sp))
                                            Text("下一练 D${next+1} · "+p.days[next].title,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=2.dp))
                                        }
                                        Text("›",style=Paper.title,color=Paper.tick)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if(day.lifts.isNotEmpty()){
                item(key="lifts_eyebrow"){
                    SectionEyebrow("今日动作","${day.lifts.count{it.allDone}} / ${day.lifts.size} 完成",modifier=Modifier.padding(top=4.dp))
                }
            }

            itemsIndexed(day.lifts,key={_,it->it.id}){_,lift->
                val e=t.exercises.getValue(lift.fig)
                val reference=remember(lift.fig,d.date){d.last(lift.fig)}
                val plateRes=plateLookup(e.fig)
                val allDone=lift.allDone
                val isSpotlight=lift.id==spotlightLiftId && !allDone
                val bestDone=lift.sets.filter{it.done && !it.warmup && it.valid}.maxByOrNull{it.grams}
                val prevSample=reference.lastOrNull{it.kg.isNotEmpty() && it.reps.isNotEmpty()}
                val statHint=when{
                    bestDone!=null -> "${bestDone.kg}kg × ${bestDone.reps}"
                    lift.targetKg.isNotBlank() -> "推荐 ${lift.targetKg}kg · 目标 ${lift.goal} 次"
                    prevSample!=null -> "上次 ${prevSample.kg}kg × ${prevSample.reps}"
                    else -> "目标 ${lift.goal} 次"
                }

                StudioCard(
                    modifier=Modifier.fillMaxWidth(),
                    contentPadding=PaddingValues(start=if(isSpotlight && day.count>0) 10.dp else 14.dp,end=14.dp,top=14.dp,bottom=14.dp),
                    onClick={focus.clearFocus();focusedLiftId=lift.id}
                ){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        if(isSpotlight && day.count>0){
                            Box(
                                Modifier.width(3.5.dp).height(46.dp)
                                    .clip(Paper.pill)
                                    .background(Paper.chartLine)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            Modifier.size(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Paper.canvas),
                            contentAlignment=Alignment.Center
                        ){
                            if(plateRes!=0){
                                Image(
                                    painterResource(plateRes),
                                    null,
                                    Modifier.fillMaxSize().padding(3.dp),
                                    contentScale=ContentScale.Fit,
                                    colorFilter=if(Paper.dark) ThumbDarkFilter else null
                                )
                            } else {
                                Text(
                                    "${lift.completed}/${lift.workingTotal}",
                                    style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),
                                    color=if(allDone) Paper.positive else Paper.ink
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(
                                e.zh,
                                style=Paper.title.copy(fontSize=17.sp,lineHeight=21.sp),
                                color=if(allDone) Paper.muted else Paper.ink,
                                maxLines=1,
                                overflow=TextOverflow.Ellipsis
                            )
                            Text(
                                "${lift.completed}/${lift.workingTotal} 组 · $statHint",
                                style=Paper.caption.copy(fontSize=12.5.sp),
                                color=if(allDone || (bestDone==null && lift.targetKg.isNotBlank())) Paper.positive else Paper.muted,
                                maxLines=1,
                                overflow=TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement=Arrangement.spacedBy(4.dp),modifier=Modifier.padding(top=2.dp)){
                                lift.sets.take(8).forEach{ s->
                                    val barColor=when{
                                        s.done && s.warmup -> Paper.brass
                                        s.done -> Paper.positive
                                        else -> Paper.inset
                                    }
                                    Box(Modifier.width(18.dp).height(4.dp).clip(Paper.pill).background(barColor))
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        if(allDone){
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(Paper.positive),
                                contentAlignment=Alignment.Center
                            ){
                                Canvas(Modifier.size(12.dp)){
                                    val sw=2.1.dp.toPx()
                                    drawLine(Color.White,Offset(size.width*.14f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                                    drawLine(Color.White,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                                }
                            }
                        } else {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(Paper.inset),
                                contentAlignment=Alignment.Center
                            ){
                                Text("›",style=Paper.title.copy(fontSize=18.sp),color=Paper.muted)
                            }
                        }
                    }
                }
            }

            if(day.lifts.isNotEmpty()){
                item(key="add"){
                    Row(Modifier.fillMaxWidth().padding(top=2.dp),verticalAlignment=Alignment.CenterVertically){
                        OutlineAction("＋ 添加动作"){modal="pick"}
                        Spacer(Modifier.weight(1f))
                        QuietAction("清空今日",color=Paper.muted,align=Alignment.CenterEnd){apply(Session(d.date))}
                    }
                }
                if(matches.isNotEmpty()){
                    item(key="stretch_section"){
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.padding(top=10.dp)){
                            SectionEyebrow(
                                "今日拉伸",
                                "${doneStretches.count{id->matches.any{it.id==id}}} / ${matches.size}"
                            )
                            AnimatedVisibility(
                                visible=allStretchesDone,
                                enter=expandVertically()+fadeIn(),
                                exit=shrinkVertically()+fadeOut()
                            ){
                                StudioCard(
                                    modifier=Modifier.fillMaxWidth(),
                                    containerColor=Paper.tint,
                                    contentPadding=PaddingValues(horizontal=16.dp,vertical=13.dp),
                                    elevation=0.dp,
                                    onClick={stretchesExpandedAfterDone=!stretchesExpandedAfterDone}
                                ){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Box(
                                            Modifier.size(26.dp).clip(CircleShape).background(Paper.positive),
                                            contentAlignment=Alignment.Center
                                        ){
                                            Canvas(Modifier.size(12.dp)){
                                                val sw=2.1.dp.toPx()
                                                drawLine(Color.White,Offset(size.width*.14f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                                                drawLine(Color.White,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                                            }
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            if(allWorkoutDone)"今日训练与拉伸已全部完成" else "今日拉伸已全部完成",
                                            style=Paper.subtitle.copy(fontSize=14.5.sp),
                                            color=Paper.positive,
                                            modifier=Modifier.weight(1f)
                                        )
                                        Text(
                                            if(stretchesExpandedAfterDone)"收起 ▴" else "查看 ▾",
                                            style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                            color=Paper.positive
                                        )
                                    }
                                }
                            }
                            if(!allStretchesDone || stretchesExpandedAfterDone){
                                // Soft inset grouped list clearly subordinates stretches under main lifts
                                StudioCard(
                                    modifier=Modifier.fillMaxWidth(),
                                    containerColor=Paper.inset,
                                    contentPadding=PaddingValues(start=16.dp,end=8.dp,top=4.dp,bottom=4.dp),
                                    elevation=0.dp
                                ){
                                    matches.forEachIndexed{idx,s->
                                        if(idx>0) Rule()
                                        val isDone=s.id in doneStretches
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .clickable{selected=s.id;modal="stretch"}
                                                .padding(vertical=6.dp),
                                            verticalAlignment=Alignment.CenterVertically
                                        ){
                                            Column(Modifier.weight(1f)){
                                                Text(s.title,style=Paper.subtitle.copy(fontSize=15.sp),color=if(isDone) Paper.muted else Paper.ink)
                                                Text(
                                                    s.group,
                                                    style=Paper.caption.copy(fontSize=12.sp),
                                                    color=Paper.positive,
                                                    modifier=Modifier.padding(top=2.dp)
                                                )
                                            }
                                            Box(
                                                Modifier.clip(Paper.pill).background(Paper.elevated.copy(alpha=0.8f))
                                                    .padding(horizontal=9.dp,vertical=4.dp)
                                            ){
                                                Text(s.dose,style=Paper.number.copy(fontSize=12.sp),color=Paper.muted)
                                            }
                                            Spacer(Modifier.width(4.dp))
                                            Box(
                                                Modifier.size(48.dp).clickable{
                                                    t.toggleStretch(day.date,s.id)
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }.semantics{contentDescription=s.title+"完成";role=Role.Checkbox},
                                                contentAlignment=Alignment.Center
                                            ){
                                                Box(
                                                    Modifier.size(26.dp).clip(CircleShape)
                                                        .background(if(isDone) Paper.positive else Color.Transparent)
                                                        .border(
                                                            width=if(isDone) 0.dp else 1.5.dp,
                                                            color=if(isDone) Color.Transparent else Paper.strong,
                                                            shape=CircleShape
                                                        ),
                                                    contentAlignment=Alignment.Center
                                                ){
                                                    if(isDone){
                                                        Canvas(Modifier.size(12.dp)){
                                                            val sw=2.dp.toPx()
                                                            drawLine(Color.White,Offset(size.width*.14f,size.height*.52f),Offset(size.width*.42f,size.height*.8f),sw,StrokeCap.Round)
                                                            drawLine(Color.White,Offset(size.width*.42f,size.height*.8f),Offset(size.width*.88f,size.height*.22f),sw,StrokeCap.Round)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(10.dp)
            .background(Brush.verticalGradient(listOf(Paper.canvas,Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent,Paper.canvas))))
        }
    }
    }

    when(modal){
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
                Row(Modifier.fillMaxWidth().padding(bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("周期课表",style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction("空白日",color=Paper.muted,align=Alignment.CenterEnd){apply(Session(d.date))}
                }
                SegmentedPill(
                    options=listOf("经典课表","AI 计划"),
                    selectedIndex=planSheetTab,
                    onSelect={planSheetTab=it},
                    modifier=Modifier.fillMaxWidth().padding(bottom=12.dp)
                )
                if(planSheetTab==0){
                    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){
                        items(plans){x->PlanRow(x,d,containerColor=Paper.canvas,elevation=0.dp){selected=x.code}}
                    }
                } else {
                    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                        PrimaryAction("＋ 搜索 / 生成新计划",Modifier.fillMaxWidth()){
                            close()
                            coach("plan")
                        }
                        if(aiPlans.isEmpty()){
                            StudioCard(
                                modifier=Modifier.fillMaxWidth(),
                                shape=RoundedCornerShape(16.dp),
                                containerColor=Paper.canvas,
                                elevation=0.dp
                            ){
                                Text("还没有保存的 AI 计划",style=Paper.subtitle,color=Paper.ink)
                                Spacer(Modifier.height(4.dp))
                                Text("点击上方按钮，输入目标（如卧推突破瓶颈、超量恢复增力计划）即可生成并自动配重。",style=Paper.caption,color=Paper.muted)
                            }
                        } else {
                            LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){
                                items(aiPlans,key={it.id}){ap->
                                    StudioCard(
                                        modifier=Modifier.fillMaxWidth(),
                                        shape=RoundedCornerShape(16.dp),
                                        containerColor=Paper.canvas,
                                        contentPadding=PaddingValues(14.dp),
                                        elevation=0.dp,
                                        onClick={close();coach("plan:${ap.id}")}
                                    ){
                                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                            Column(Modifier.weight(1f)){
                                                Text(ap.name,style=Paper.subtitle,maxLines=1,overflow=TextOverflow.Ellipsis)
                                                Text(
                                                    "${ap.goalTag} · ${ap.weeks} 周 · ${ap.days.size} 练",
                                                    style=Paper.caption,
                                                    color=Paper.positive,
                                                    modifier=Modifier.padding(top=2.dp)
                                                )
                                            }
                                            Text("查看 ›",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }else{
                Row(Modifier.fillMaxWidth().padding(bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(p.name,style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction(if(showSource)"收起" else "出处",color=Paper.muted,align=Alignment.CenterEnd){showSource=!showSource}
                    Spacer(Modifier.width(16.dp))
                    QuietAction("‹ 全部",color=Paper.ink,align=Alignment.CenterEnd){selected=""}
                }
                if(showSource){
                    Text(p.source,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(bottom=8.dp))
                }
                LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){
                    itemsIndexed(p.days){i,x->
                        val rec=i==d.next(p)
                        StudioCard(
                            modifier=Modifier.fillMaxWidth(),
                            shape=RoundedCornerShape(16.dp),
                            containerColor=if(rec) Paper.tint else Paper.canvas,
                            contentPadding=PaddingValues(14.dp),
                            elevation=0.dp,
                            onClick={apply(p.applyTo(d.date,i))}
                        ){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Row(Modifier.width(36.dp),verticalAlignment=Alignment.CenterVertically){
                                    if(rec){
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.positive))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text("D${i+1}",style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),color=if(rec)Paper.positive else Paper.muted)
                                }
                                Text(x.title,style=Paper.subtitle,modifier=Modifier.weight(1f))
                                Text(
                                    if((p.code to i) in d.customDays)"已调整" else "${x.items.size} 项",
                                    style=Paper.micro,
                                    color=if(rec)Paper.positive else Paper.muted
                                )
                                Spacer(Modifier.width(8.dp))
                                OutlineAction("编辑"){editPlan(p.applyTo(d.date,i),false)}
                            }
                            Text(
                                x.items.joinToString(" / "){t.exercises.getValue(it.fig).zh.toCharArray().joinToString("\u2060")},
                                style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
                                color=Paper.muted,
                                modifier=Modifier.padding(start=36.dp,top=4.dp)
                            )
                            if(showSource)x.items.forEach{item->
                                Text(item.source,style=Paper.caption,color=Paper.tertiary,modifier=Modifier.padding(start=36.dp,top=6.dp))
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
            StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(22.dp)){
                Text(msg,style=Paper.label.copy(lineHeight=22.sp),color=Paper.ink)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",color=Paper.muted,align=Alignment.CenterEnd){ask=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("确认"){ask=null;commit()}
                }
            }
        }
    }
}

@Composable private fun PlanRow(
    p:Plan,
    d:Diary,
    containerColor:Color=Paper.elevated,
    elevation:Dp=if(Paper.dark) 0.dp else 8.dp,
    choose:()->Unit
){
    val next=d.next(p)
    StudioCard(
        modifier=Modifier.fillMaxWidth(),
        shape=RoundedCornerShape(18.dp),
        containerColor=containerColor,
        contentPadding=PaddingValues(16.dp),
        elevation=elevation,
        onClick=choose
    ){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Paper.canvas),
                contentAlignment=Alignment.Center
            ){
                Row{
                    Text("${p.days.size}",style=Paper.number.copy(fontSize=18.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink,modifier=Modifier.alignByBaseline())
                    Text("天",style=Paper.caption.copy(fontSize=10.5.sp),color=Paper.muted,modifier=Modifier.alignByBaseline())
                }
            }
            Column(Modifier.weight(1f).padding(horizontal=14.dp)){
                Text(p.name,style=Paper.subtitle)
                Text("下一练 D${next+1} · "+p.days[next].title,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=2.dp))
            }
            Text("›",style=Paper.title,color=Paper.tick)
        }
    }
}

@Composable private fun Picker(
    t:Training,
    fig:String?,
    activeFigs:Set<String>,
    activeLabel:String="已在今日",
    pick:(Exercise)->Unit
){
    var q by rememberSaveable{mutableStateOf("")}
    val index=remember{AtlasIndex(t.catalog)}
    val recommended=remember(fig){fig?.let(t::substitutes).orEmpty()}
    val plateLookup=LocalPlate.current
    Text(if(fig==null)"添加动作" else "替换 · "+t.exercises.getValue(fig).zh,style=Paper.title)
    BasicTextField(
        q,
        {q=it},
        singleLine=true,
        modifier=Modifier.fillMaxWidth().padding(vertical=12.dp)
            .clip(Paper.pill)
            .background(Paper.inset)
            .heightIn(min=48.dp)
            .padding(horizontal=16.dp,vertical=12.dp)
            .semantics{contentDescription="搜索训练动作"},
        textStyle=Paper.label.copy(color=Paper.ink),
        cursorBrush=SolidColor(Paper.action),
        decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){
            if(q.isEmpty())Text("搜动作、部位或器械",style=Paper.label,color=Paper.muted)
            inner()
        }}
    )
    val hits=remember(q){index.search(q).filter{it.kind!=Match.RISK && it.kind!=Match.ISSUE}.map{it.exercise}.filter{it.fig!=fig}}
    val sameRegion=if(recommended.isEmpty() && fig!=null)
        hits.filter{it.region==t.exercises.getValue(fig).region}.sortedByDescending{
            it.zh.takeLast(2)==t.exercises.getValue(fig).zh.takeLast(2)
        } else emptyList()
    val top=if(q.isBlank())recommended.ifEmpty{sameRegion} else emptyList()
    val reason=if(recommended.isEmpty())"同部位备选" else "相同主练肌群"
    if(redFlag(q))Text(STOP,color=Paper.warning,style=Paper.label)
    else LazyColumn(Modifier.heightIn(max=440.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(hits.isEmpty())item{Text("没有匹配的动作",style=Paper.label,color=Paper.muted,modifier=Modifier.padding(vertical=12.dp))}
        for((name,options) in listOf(reason to top,"全部动作" to hits-top.toSet())){
            if(options.isEmpty())continue
            item{SectionEyebrow(name,modifier=Modifier.padding(top=6.dp,bottom=2.dp))}
            items(options){e->
                val plate=plateLookup(e.fig)
                val alreadyIn=e.fig in activeFigs
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Paper.canvas)
                        .clickable{pick(e)}
                        .heightIn(min=58.dp)
                        .padding(horizontal=12.dp,vertical=8.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    if(plate!=0){
                        Image(painterResource(plate),null,Modifier.size(42.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)){
                        Text(e.zh,style=Paper.subtitle.copy(fontSize=15.sp),color=Paper.ink,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(e.region+" · "+e.equipment,style=Paper.caption,color=Paper.muted)
                    }
                    if(alreadyIn){
                        Text(
                            activeLabel,
                            style=Paper.caption.copy(fontSize=11.5.sp,fontWeight=FontWeight.SemiBold),
                            color=Paper.positive,
                            modifier=Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=9.dp,vertical=4.dp)
                        )
                    }
                }
            }
        }
    }
}
