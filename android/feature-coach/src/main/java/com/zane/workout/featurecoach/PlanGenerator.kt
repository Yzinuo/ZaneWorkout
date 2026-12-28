package com.zane.workout.featurecoach

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable fun PlanGenerator(
    t:Training,
    initialPlanId:String?=null,
    onApplied:()->Unit,
    back:()->Unit
){
    val ctx=LocalContext.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    val diary by t.diary.collectAsState()
    val savedPlans by t.aiPlans.collectAsState()

    var activePlanId by rememberSaveable{mutableStateOf(initialPlanId)}
    val viewingPlan=activePlanId?.let{id->savedPlans.find{it.id==id}}

    var goal by rememberSaveable{mutableStateOf("")}
    var category by rememberSaveable{mutableStateOf("自动")}
    var weeks by rememberSaveable{mutableIntStateOf(4)}
    var daysPerWeek by rememberSaveable{mutableIntStateOf(4)}
    var enableWeb by rememberSaveable{mutableStateOf(true)}
    var showBenchmarks by rememberSaveable{mutableStateOf(false)}
    var selectedBenchFig by rememberSaveable{mutableStateOf("FIG.002")}
    var benchKg by rememberSaveable{mutableStateOf("")}
    var benchReps by rememberSaveable{mutableStateOf("")}
    var benchmarks by remember{mutableStateOf(listOf<ManualBenchmark>())}

    var busy by remember{mutableStateOf(false)}
    var errorMsg by remember{mutableStateOf("")}
    var safetyMsg by remember{mutableStateOf<String?>(null)}
    var pendingApply by remember{mutableStateOf<Pair<AiPlan,AiPlanDay>?>(null)}
    var confirmDelete by remember{mutableStateOf<AiPlan?>(null)}

    val presets=remember {
        listOf(
            "卧推突破瓶颈 · 4周波浪计划",
            "超量恢复增力计划",
            "三大项 5×5 力量推进",
            "胸背弱项增肌强化"
        )
    }
    val benchCandidates=remember {
        listOf("FIG.002","FIG.020","FIG.003","FIG.001","FIG.014","FIG.011")
            .mapNotNull{t.exercises[it]}
    }
    val detectedCount=remember(diary.history){
        diary.history.flatMap{it.lifts}.filter{it.completed>0}.map{it.fig}.distinct().size
    }

    fun submit(){
        val trimmed=goal.trim()
        if(trimmed.isEmpty() || busy) return
        focus.clearFocus()
        errorMsg=""
        safetyMsg=null
        if(redFlag(trimmed)){
            safetyMsg=STOP
            return
        }
        busy=true
        scope.launch {
            val res=try {
                Result.success(
                    Config.read(ctx).generateAiPlan(
                        t=t,
                        goal=trimmed,
                        category=category,
                        weeks=weeks,
                        daysPerWeek=daysPerWeek,
                        enableWebSearch=enableWeb,
                        benchmarks=benchmarks
                    )
                )
            } catch(x:CancellationException){ throw x }
            catch(e:HttpStatusException){
                val msg=when(e.code){
                    404 -> "云端尚未部署新接口 /v1/plans/generate，请更新部署 backend-go 后再试"
                    503 -> e.serverMessage.ifBlank{"AI 计划服务暂不可用，请检查服务器 DeepSeek API Key 配置"}
                    else -> e.serverMessage.ifBlank{"请求失败（HTTP ${e.code}），请稍后重试"}
                }
                Result.failure(Exception(msg))
            } catch(_:SecurityException){
                Result.failure(Exception("服务令牌校验失败，请前往「我的 → 设置 → AI 与云端服务」检查"))
            } catch(_:Exception){
                Result.failure(Exception("未能连接云端服务，请检查网络或服务地址"))
            }
            busy=false
            res.onSuccess { out->
                if(out.safetyAlert!=null){
                    safetyMsg=out.safetyAlert
                } else if(out.plan!=null){
                    t.saveAiPlan(out.plan)
                    activePlanId=out.plan.id
                }
            }.onFailure {
                errorMsg=it.message ?: "生成失败，请稍后重试"
            }
        }
    }

    fun applyDay(plan:AiPlan, day:AiPlanDay){
        val today=t.diary.value.today
        if(today.lifts.isNotEmpty()){
            pendingApply=plan to day
        } else {
            t.edit(day.toSession(t.diary.value.date, plan))
            onApplied()
        }
    }

    if(viewingPlan!=null){
        BackHandler{
            if(initialPlanId!=null) back() else activePlanId=null
        }
        PlanDetailView(
            plan=viewingPlan,
            onBack={ if(initialPlanId!=null) back() else activePlanId=null },
            onApplyDay={day->applyDay(viewingPlan, day)},
            onDelete={confirmDelete=viewingPlan}
        )
    } else {
        Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()){
            TopBar("AI 定制计划",if(detectedCount>0)"已读取 $detectedCount 项历史动作" else "支持增力 · 增肌 · 破瓶颈",back)
            Box(Modifier.weight(1f).fillMaxWidth()){
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal=Paper.gutter,vertical=10.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)
                ){
                    if(safetyMsg!=null){
                        StudioCard(modifier=Modifier.fillMaxWidth(),containerColor=Paper.warning,elevation=0.dp){
                            Text("安全停练提示",style=Paper.title,color=Color.White)
                            Spacer(Modifier.height(6.dp))
                            Text(safetyMsg.orEmpty(),style=Paper.label.copy(lineHeight=22.sp),color=Color.White)
                        }
                    }

                    // Goal input card
                    StudioCard(modifier=Modifier.fillMaxWidth()){
                        Text("你想达成什么目标？",style=Paper.subtitle,color=Paper.ink)
                        Spacer(Modifier.height(8.dp))
                        BasicTextField(
                            value=goal,
                            onValueChange={goal=it.take(400);errorMsg="";safetyMsg=null},
                            cursorBrush=SolidColor(Paper.action),
                            modifier=Modifier.fillMaxWidth().heightIn(min=84.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Paper.inset)
                                .padding(14.dp),
                            textStyle=Paper.label.copy(color=Paper.ink,fontSize=15.sp,lineHeight=22.sp),
                            decorationBox={inner->
                                Box(contentAlignment=Alignment.TopStart){
                                    if(goal.isEmpty()) Text("例如：卧推卡在 80kg 两个月，想要 4 周超量恢复突破瓶颈",style=Paper.label,color=Paper.muted)
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            presets.forEach{p->
                                Chip(p,selected=goal==p,textColor=Paper.ink){goal=p;errorMsg="";safetyMsg=null}
                            }
                        }
                    }

                    // Goal & Cycle selector card
                    StudioCard(modifier=Modifier.fillMaxWidth(),verticalGap=12.dp){
                        val cats=listOf("自动","增力","增肌","破瓶颈")
                        Text("计划倾向",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.muted)
                        SegmentedPill(
                            options=cats,
                            selectedIndex=cats.indexOf(category).coerceAtLeast(0),
                            onSelect={category=cats[it]},
                            modifier=Modifier.fillMaxWidth()
                        )
                        val weekOpts=listOf(0 to "智能", 1 to "单日", 2 to "2 周", 4 to "4 周")
                        Text("周期长度",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.muted)
                        SegmentedPill(
                            options=weekOpts.map{it.second},
                            selectedIndex=weekOpts.indexOfFirst{it.first==weeks}.coerceAtLeast(0),
                            onSelect={weeks=weekOpts[it].first},
                            modifier=Modifier.fillMaxWidth()
                        )
                        if(weeks!=1){
                            val dayOpts=listOf(3,4,5)
                            Text("每周训练日",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.muted)
                            SegmentedPill(
                                options=dayOpts.map{"$it 天/周"},
                                selectedIndex=dayOpts.indexOf(daysPerWeek).coerceAtLeast(1),
                                onSelect={daysPerWeek=dayOpts[it]},
                                modifier=Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Optional manual benchmark overrides (cold-start 1RM)
                    StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=10.dp)){
                        Row(
                            Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{showBenchmarks=!showBenchmarks},
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            Column(Modifier.weight(1f)){
                                Text("补充参考成绩（可选）",style=Paper.subtitle.copy(fontSize=15.sp),color=Paper.ink)
                                Text(
                                    if(benchmarks.isEmpty())"暂无历史记录的动作可在此手填成绩来算推荐重量"
                                    else "已填 ${benchmarks.size} 项参考成绩（优先覆盖历史推算）",
                                    style=Paper.caption,
                                    color=if(benchmarks.isEmpty()) Paper.muted else Paper.positive
                                )
                            }
                            Text(if(showBenchmarks)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                        }
                        if(showBenchmarks){
                            Column(Modifier.padding(top=8.dp,bottom=6.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                                ){
                                    benchCandidates.forEach{ex->
                                        Chip(ex.zh,selected=selectedBenchFig==ex.fig){selectedBenchFig=ex.fig}
                                    }
                                }
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    BasicTextField(
                                        value=benchKg,
                                        onValueChange={raw->
                                            val v=raw.replace(',','.')
                                            if(v.matches(Regex("[0-9]{0,3}(\\.[0-9]{0,1})?"))) benchKg=v
                                        },
                                        singleLine=true,
                                        cursorBrush=SolidColor(Paper.action),
                                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                                        textStyle=Paper.number.copy(fontSize=14.5.sp,color=Paper.ink,textAlign=TextAlign.Center),
                                        modifier=Modifier.weight(1f).height(44.dp).clip(Paper.corner).background(Paper.inset).padding(horizontal=10.dp),
                                        decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                            if(benchKg.isEmpty()) Text("重量 kg",style=Paper.caption,color=Paper.tick)
                                            inner()
                                        }}
                                    )
                                    Text("×",style=Paper.micro,color=Paper.muted)
                                    BasicTextField(
                                        value=benchReps,
                                        onValueChange={raw-> if(raw.matches(Regex("[0-9]{0,2}"))) benchReps=raw },
                                        singleLine=true,
                                        cursorBrush=SolidColor(Paper.action),
                                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                                        textStyle=Paper.number.copy(fontSize=14.5.sp,color=Paper.ink,textAlign=TextAlign.Center),
                                        modifier=Modifier.weight(0.8f).height(44.dp).clip(Paper.corner).background(Paper.inset).padding(horizontal=10.dp),
                                        decorationBox={inner->Box(contentAlignment=Alignment.Center){
                                            if(benchReps.isEmpty()) Text("次数",style=Paper.caption,color=Paper.tick)
                                            inner()
                                        }}
                                    )
                                    OutlineAction("加入",selected=true,activeColor=Paper.positive){
                                        val w=benchKg.toDoubleOrNull() ?: 0.0
                                        val r=benchReps.toIntOrNull() ?: 0
                                        if(w>0.0 && r>0){
                                            benchmarks=benchmarks.filterNot{it.fig==selectedBenchFig}+ManualBenchmark(selectedBenchFig,w,r)
                                            benchKg="";benchReps=""
                                        }
                                    }
                                }
                                benchmarks.forEach{mb->
                                    val ex=t.exercises[mb.fig] ?: return@forEach
                                    val rm=estimateEpley1Rm(mb.weightKg,mb.reps)
                                    Row(
                                        Modifier.fillMaxWidth().clip(Paper.pill).background(Paper.canvas).padding(start=12.dp,end=4.dp,top=4.dp,bottom=4.dp),
                                        verticalAlignment=Alignment.CenterVertically
                                    ){
                                        Text(
                                            "${ex.zh} ${mb.weightKg.toBigDecimal().stripTrailingZeros().toPlainString()}kg×${mb.reps}  ·  估 1RM ${String.format(Locale.US,"%.1f",rm)} kg",
                                            style=Paper.caption,
                                            color=Paper.ink,
                                            modifier=Modifier.weight(1f)
                                        )
                                        Box(Modifier.size(34.dp).clickable{benchmarks=benchmarks.filterNot{it.fig==mb.fig}},contentAlignment=Alignment.Center){
                                            Text("×",style=Paper.label,color=Paper.muted)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Web search toggle card
                    StudioCard(
                        modifier=Modifier.fillMaxWidth(),
                        contentPadding=PaddingValues(horizontal=16.dp,vertical=14.dp),
                        onClick={ if(!busy) enableWeb=!enableWeb }
                    ){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(if(enableWeb) Paper.positive else Paper.tick))
                                    Spacer(Modifier.width(8.dp))
                                    Text("结合教材 RAG + 联网检索周期方案",style=Paper.subtitle.copy(fontSize=14.5.sp),color=Paper.ink)
                                }
                                Text(
                                    if(enableWeb)"同步检索本地教材与权威力量训练文献（约 6–12 秒）"
                                    else "仅结合本地 9 本教材编制计划",
                                    style=Paper.caption,
                                    color=Paper.muted,
                                    modifier=Modifier.padding(start=15.dp,top=2.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.clip(Paper.pill)
                                    .background(if(enableWeb) Paper.positive else Paper.inset)
                                    .padding(horizontal=12.dp,vertical=6.dp)
                            ){
                                Text(if(enableWeb)"已开" else "已关",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=if(enableWeb) Color.White else Paper.muted)
                            }
                        }
                    }

                    if(savedPlans.isNotEmpty()){
                        SectionEyebrow("已保存的 AI 计划","${savedPlans.size} 套",modifier=Modifier.padding(top=4.dp))
                        savedPlans.forEach{p->
                            StudioCard(
                                modifier=Modifier.fillMaxWidth(),
                                contentPadding=PaddingValues(16.dp),
                                onClick={activePlanId=p.id}
                            ){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f)){
                                        Text(p.name,style=Paper.subtitle,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Text("${p.goalTag} · ${p.weeks} 周 · ${p.days.size} 练",style=Paper.caption,color=Paper.positive,modifier=Modifier.padding(top=2.dp))
                                    }
                                    Text("查看 ›",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent,Paper.canvas))))
            }

            Column(
                Modifier.fillMaxWidth().background(Paper.canvas).padding(horizontal=Paper.gutter,vertical=12.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)
            ){
                if(errorMsg.isNotEmpty()){
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Paper.warnFill).padding(horizontal=12.dp,vertical=9.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.warning))
                        Spacer(Modifier.width(8.dp))
                        Text(errorMsg,style=Paper.caption.copy(lineHeight=18.sp),color=Paper.warning)
                    }
                }
                PrimaryAction(
                    text=if(busy)"正在编排周期与配重…" else "生成专属计划与推荐重量",
                    modifier=Modifier.fillMaxWidth(),
                    enabled=!busy && goal.isNotBlank()
                ){ submit() }
            }
        }
    }

    pendingApply?.let{(plan,day)->
        androidx.compose.ui.window.Dialog(onDismissRequest={pendingApply=null}){
            StudioCard(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(22.dp)){
                Text("用「${day.title}」替换今日训练清单？现有动作记录将被清除。",style=Paper.label.copy(lineHeight=22.sp))
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",color=Paper.muted,align=Alignment.CenterEnd){pendingApply=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("套用到今日"){
                        val target=day.toSession(t.diary.value.date,plan)
                        pendingApply=null
                        t.edit(target)
                        onApplied()
                    }
                }
            }
        }
    }

    confirmDelete?.let{plan->
        androidx.compose.ui.window.Dialog(onDismissRequest={confirmDelete=null}){
            StudioCard(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(22.dp)){
                Text("删除已保存计划「${plan.name}」？（已套用的历史记录不受影响）",style=Paper.label.copy(lineHeight=22.sp))
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",color=Paper.muted,align=Alignment.CenterEnd){confirmDelete=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("删除"){
                        t.deleteAiPlan(plan.id)
                        confirmDelete=null
                        if(initialPlanId!=null) back() else activePlanId=null
                    }
                }
            }
        }
    }
}

@Composable private fun StudioCard(modifier:Modifier=Modifier, verticalGap:Dp, content:@Composable ColumnScope.()->Unit){
    StudioCard(modifier=modifier){
        Column(verticalArrangement=Arrangement.spacedBy(verticalGap), content=content)
    }
}

@Composable private fun PlanDetailView(
    plan:AiPlan,
    onBack:()->Unit,
    onApplyDay:(AiPlanDay)->Unit,
    onDelete:()->Unit
){
    val ctx=LocalContext.current
    val availableWeeks=remember(plan.days){plan.days.map{it.week}.distinct().sorted()}
    var activeWeek by rememberSaveable(plan.id){mutableIntStateOf(availableWeeks.firstOrNull() ?: 1)}
    var sourcesOpen by remember{mutableStateOf(false)}
    val weekDays=remember(plan.days,activeWeek){plan.days.filter{it.week==activeWeek}}

    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        TopBar(plan.name,"${plan.goalTag} · ${plan.weeks} 周 · ${plan.days.size} 练",onBack)
        Box(Modifier.weight(1f).fillMaxWidth()){
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal=Paper.gutter,vertical=10.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)
            ){
                // Hero summary + supercompensation principle
                StudioCard(modifier=Modifier.fillMaxWidth()){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Box(Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=10.dp,vertical=4.dp)){
                            Text(plan.goalTag,style=Paper.caption.copy(fontSize=12.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive)
                        }
                        if(plan.weeks>1){
                            Box(Modifier.clip(Paper.pill).background(Paper.inset).padding(horizontal=10.dp,vertical=4.dp)){
                                Text("${plan.weeks} 周周期",style=Paper.micro,color=Paper.muted)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        QuietAction("删除",color=Paper.warning,align=Alignment.CenterEnd,onClick=onDelete)
                    }
                    if(plan.summary.isNotBlank()){
                        Spacer(Modifier.height(8.dp))
                        Text(plan.summary,style=Paper.label.copy(lineHeight=22.sp),color=Paper.ink)
                    }
                    if(plan.principle.isNotBlank()){
                        Spacer(Modifier.height(10.dp))
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Paper.inset).padding(12.dp)
                        ){
                            Text("周期与超量恢复逻辑",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                            Spacer(Modifier.height(3.dp))
                            Text(plan.principle,style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),color=Paper.ink)
                        }
                    }
                }

                // Week selector pills
                if(availableWeeks.size>1){
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)
                    ){
                        availableWeeks.forEach{wk->
                            Chip("第 $wk 周",selected=activeWeek==wk){activeWeek=wk}
                        }
                    }
                }

                // Day cards
                weekDays.forEach{day->
                    StudioCard(modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=9.dp,vertical=3.dp)){
                                Text(day.phase.ifBlank{"主训"},style=Paper.caption.copy(fontSize=11.5.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(day.title,style=Paper.title.copy(fontSize=17.sp),modifier=Modifier.weight(1f))
                        }
                        if(day.focus.isNotBlank()){
                            Text(day.focus,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=4.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                            day.items.forEachIndexed{idx,it->
                                if(idx>0) Rule()
                                Column(verticalArrangement=Arrangement.spacedBy(3.dp)){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Text(it.name,style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                                        Text("${it.sets}×${it.reps}",style=Paper.number.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                    }
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        val pillText=if(it.recommendedKg.isNotBlank()) "推荐 ${it.recommendedKg} kg" else it.rpe.ifBlank{"首组试重"}
                                        Box(
                                            Modifier.clip(Paper.pill)
                                                .background(if(it.recommendedKg.isNotBlank()) Paper.tint else Paper.inset)
                                                .padding(horizontal=9.dp,vertical=3.dp)
                                        ){
                                            Text(
                                                pillText,
                                                style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),
                                                color=if(it.recommendedKg.isNotBlank()) Paper.positive else Paper.muted
                                            )
                                        }
                                        Text(it.weightNote,style=Paper.caption.copy(fontSize=11.5.sp),color=Paper.tertiary,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                                    }
                                    if(it.cue.isNotBlank()){
                                        Text(it.cue,style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.muted)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction("套用到今日训练",Modifier.fillMaxWidth()){onApplyDay(day)}
                    }
                }

                // Collapsible citations card
                if(plan.citations.isNotEmpty() || plan.webSources.isNotEmpty()){
                    val summary=buildList{
                        if(plan.citations.isNotEmpty()) add("${plan.citations.size} 条教材依据")
                        if(plan.webSources.isNotEmpty()) add("${plan.webSources.size} 条联网参考")
                    }.joinToString(" · ")
                    StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{sourcesOpen=!sourcesOpen},verticalAlignment=Alignment.CenterVertically){
                            Text("参考出处 · $summary",style=Paper.caption,color=Paper.muted,modifier=Modifier.weight(1f))
                            Text(if(sourcesOpen)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                        }
                        if(sourcesOpen){
                            plan.citations.forEach{cit->
                                val clean=cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub")
                                Column(Modifier.padding(top=6.dp,bottom=6.dp)){
                                    Text(listOf(clean,cit.locator,cit.section).filter{it.isNotBlank()}.joinToString(" · "),style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.brass)
                                    Text(cit.excerpt,style=Paper.caption.copy(lineHeight=19.sp),color=Paper.ink)
                                }
                            }
                            if(plan.webSources.isNotEmpty() && plan.citations.isNotEmpty()) Rule()
                            plan.webSources.forEach{w->
                                Column(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                        .clickable{runCatching{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(w.url)))}}
                                        .padding(vertical=6.dp)
                                ){
                                    Text(w.title,style=Paper.label.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                    if(w.domain.isNotBlank()) Text(w.domain+" ↗",style=Paper.micro,color=Paper.positive)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent,Paper.canvas))))
        }
    }
}
