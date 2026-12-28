package com.zane.workout.featurecoach

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coreanatomy3d.AnatomyStage
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.*

private enum class CoachStep { PICK_3D, DESCRIBE, RESULT }

@Composable fun Coach(
    t:Training,
    e:Exercise,
    back:()->Unit,
    initialObservation:Observation?=null,
    initialStep:Int?=null
){
    val ctx=LocalContext.current
    val focus=LocalFocusManager.current
    val haptic=LocalHapticFeedback.current
    val scope=rememberCoroutineScope()
    val sex=t.book.sex
    val nodes=t.catalog.nodes.getValue(sex)

    var stepIndex by rememberSaveable(e.fig){mutableStateOf(initialStep)}
    val fault=stepIndex?.let{e.lesson.faults.getOrNull(it)}
    val binding=remember(e,sex,fault,nodes){
        val base=e.roles.getValue(sex)
        fault?.binding(base,nodes) ?: base
    }
    val display=remember(e,sex,binding){e.copy(roles=mapOf(sex to binding.copy(symptom=true)))}

    // Two-step wizard state: start at full-screen 3D pick unless coming from a specific fault card
    var currentStep by rememberSaveable(e.fig){
        mutableStateOf(if(initialStep!=null || initialObservation!=null) CoachStep.DESCRIBE else CoachStep.PICK_3D)
    }
    var activeRole by rememberSaveable(e.fig){mutableStateOf(PartRole.COMPENSATING)}
    var markedList by rememberSaveable(e.fig){mutableStateOf(listOf<MarkedPart>())}
    var lastPickedId by remember(e.fig){mutableStateOf<Int?>(null)}
    var peel by rememberSaveable(e.fig){mutableStateOf(false)}
    var reset by remember{mutableIntStateOf(0)}
    var flip by remember{mutableIntStateOf(0)}

    var tags by rememberSaveable(e.fig){mutableStateOf(listOf<String>())}
    var note by rememberSaveable(e.fig){mutableStateOf("")}
    var feedback by rememberSaveable(e.fig){mutableStateOf("")}
    var enableWebSearch by rememberSaveable(e.fig){mutableStateOf(true)}

    var answer by remember{mutableStateOf<Answer?>(null)}
    var busy by remember{mutableStateOf(false)}
    var followOpen by remember{mutableStateOf(false)}
    var stageInResult by rememberSaveable(e.fig){mutableStateOf(true)}
    var resultFocusId by remember{mutableStateOf<Int?>(null)}
    var sourcesExpanded by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var saved by remember{mutableStateOf(false)}
    var undo by remember{mutableStateOf("")}
    val scroll=rememberScrollState()

    val compensatingSet=remember(markedList,answer){
        val fromMarks=markedList.filter{it.role==PartRole.COMPENSATING}.map{it.id}.toSet()
        val res=answer
        if(res!=null && fromMarks.isEmpty()) res.compensatingIds.toSet() else fromMarks
    }
    val discomfortSet=remember(markedList){
        markedList.filter{it.role==PartRole.DISCOMFORT}.map{it.id}.toSet()
    }
    val combinedInput=(tags+note+(if(followOpen)feedback else "")).joinToString(" ")
    val hasRedFlag=redFlag(combinedInput)

    val speech=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ r->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { spoken->
            if(followOpen) feedback=(if(feedback.isBlank()) spoken else "$feedback $spoken").take(500)
            else note=(if(note.isBlank()) spoken else "$note $spoken").take(500)
        }
    }

    fun launchSpeech(){
        if(busy)return
        try {
            speech.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN")
            )
        } catch(_:Exception){
            message="设备未提供语音识别，请用文字输入"
        }
    }

    fun toggle3DPart(id:Int){
        val existing=markedList.find{it.id==id}
        if(existing!=null){
            markedList=markedList.filterNot{it.id==id}
            if(lastPickedId==id) lastPickedId=markedList.lastOrNull()?.id
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else {
            if(markedList.size>=6){
                message="最多同时标出 6 个部位"
                return
            }
            markedList=markedList+MarkedPart(id,activeRole)
            lastPickedId=id
            message=""
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun togglePartRole(id:Int){
        markedList=markedList.map { p->
            if(p.id==id) p.copy(role=if(p.role==PartRole.COMPENSATING) PartRole.DISCOMFORT else PartRole.COMPENSATING)
            else p
        }
    }

    fun localFallback(why:String):Answer = offline(
        e=e,
        sex=sex,
        markedParts=markedList,
        nodes=nodes,
        why=why,
        tags=tags,
        note=if(followOpen && feedback.isNotBlank()) "$note $feedback" else note,
        observation=initialObservation,
        step=fault
    )

    fun submit(isFollowup:Boolean){
        if(busy)return
        focus.clearFocus()
        val prevJson=if(isFollowup) answer?.previous else null
        val followText=feedback.ifBlank{"试了一组还是不太对，请进一步分析"}
        busy=true
        message=""
        scope.launch {
            val next=try {
                Config.read(ctx).request(
                    t=t,
                    e=e,
                    sex=sex,
                    markedParts=markedList,
                    tags=tags,
                    note=note,
                    old=prevJson,
                    feedback=followText,
                    enableWebSearch=enableWebSearch,
                    observation=initialObservation,
                    step=fault
                )
            } catch(x:CancellationException){ throw x }
            catch(_:SecurityException){ localFallback("服务令牌校验未通过") }
            catch(_:IllegalArgumentException){ localFallback("返回格式未通过核对") }
            catch(_:Exception){ localFallback("暂未连接云端") }
            busy=false
            answer=next
            sourcesExpanded=false
            saved=false
            followOpen=false
            feedback=""
            resultFocusId=null
            stageInResult=true
            reset++
            currentStep=CoachStep.RESULT
            scroll.scrollTo(0)
        }
    }

    BackHandler(enabled=currentStep!=CoachStep.PICK_3D && !busy){
        currentStep=when(currentStep){
            CoachStep.RESULT -> CoachStep.DESCRIBE
            CoachStep.DESCRIBE -> CoachStep.PICK_3D
            CoachStep.PICK_3D -> CoachStep.PICK_3D
        }
    }

    val primeSummary=remember(sex,e.fig){nodes.summary(binding.prime)}

    AnimatedContent(
        targetState=currentStep,
        modifier=Modifier.fillMaxSize().background(Paper.canvas).imePadding(),
        transitionSpec={
            val forward=targetState.ordinal>=initialState.ordinal
            (slideInHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){ if(forward) it/5 else -it/5 } + fadeIn()) togetherWith
                (slideOutHorizontally(spring(dampingRatio=0.9f,stiffness=420f)){ if(forward) -it/6 else it/6 } + fadeOut())
        },
        label="coach_step"
    ){ step->
    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        when(step){
            CoachStep.PICK_3D -> {
                TopBar(e.zh,"点选感受部位",back,trailing={ StepIndicator(step=0) })
                // Full-screen 3D picking canvas
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()){
                    AnatomyStage(
                        exercise=display,
                        sex=sex,
                        nodes=nodes,
                        selected=lastPickedId,
                        error=false,
                        peel=peel,
                        reset=reset,
                        flip=flip,
                        autoReveal=true,
                        progress=0f,
                        onPick={ id-> if(!busy) toggle3DPart(id) },
                        onAnimation={},
                        overlay={},
                        preview={ Text("载入 3D 解剖模型…",style=Paper.caption,color=Paper.muted) },
                        markedCompensating=compensatingSet,
                        markedDiscomfort=discomfortSet
                    )
                    // Top-left minimal tri-color legend
                    Row(
                        Modifier.align(Alignment.TopStart).padding(10.dp)
                            .shadow(if(Paper.dark) 0.dp else 6.dp,Paper.pill,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                            .clip(Paper.pill)
                            .background(Paper.elevated.copy(alpha=.92f))
                            .padding(horizontal=11.dp,vertical=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        LegendDot(Paper.positive,"目标")
                        LegendDot(Paper.warning,"代偿")
                        LegendDot(Paper.assist,"不适")
                    }
                    // Top-right 3D controls (peel / flip / reset)
                    Row(
                        Modifier.align(Alignment.TopEnd).padding(6.dp),
                        horizontalArrangement=Arrangement.spacedBy(6.dp)
                    ){
                        StageToolChip(if(peel)"还原浅层" else "剥离浅层",peel){ peel=!peel }
                        StageToolChip("转面",false){ flip++ }
                        StageToolChip("复位",false){ lastPickedId=null; reset++ }
                    }
                    // In-stage immediate visual confirmation of last picked muscle
                    val pickedPart=lastPickedId?.let{ id-> markedList.find{it.id==id} }
                    if(pickedPart!=null){
                        val pickedName=nodes[pickedPart.id]?.zh ?: "#${pickedPart.id}"
                        val badgeColor=if(pickedPart.role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                        Row(
                            Modifier.align(Alignment.BottomCenter).padding(bottom=66.dp)
                                .shadow(if(Paper.dark) 0.dp else 8.dp,Paper.pill,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                                .clip(Paper.pill)
                                .background(Paper.action)
                                .padding(horizontal=13.dp,vertical=6.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            Box(Modifier.size(6.dp).clip(CircleShape).background(badgeColor))
                            Spacer(Modifier.width(6.dp))
                            Text(pickedName,style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),color=Paper.onAction)
                        }
                    }
                    // Bottom-center role toggle pill floating above tray
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom=14.dp)
                            .shadow(if(Paper.dark) 0.dp else 10.dp,Paper.pill,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                            .clip(Paper.pill)
                            .background(Paper.elevated.copy(alpha=.96f))
                            .padding(4.dp),
                        horizontalArrangement=Arrangement.spacedBy(4.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        PartRole.entries.forEach { role->
                            val active=activeRole==role
                            val dotColor=if(role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                            Row(
                                Modifier.heightIn(min=40.dp).clip(Paper.pill)
                                    .background(if(active) Paper.action else Color.Transparent)
                                    .clickable{ activeRole=role }
                                    .padding(horizontal=14.dp,vertical=8.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "标为${role.label}",
                                    style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=if(active)FontWeight.SemiBold else FontWeight.Normal),
                                    color=if(active) Paper.onAction else Paper.ink
                                )
                            }
                        }
                    }
                }
                // Bottom tray: selected muscles + wizard navigation
                val trayShape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp)
                Column(
                    Modifier.fillMaxWidth()
                        .shadow(if(Paper.dark) 0.dp else 14.dp,trayShape,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                        .clip(trayShape)
                        .background(Paper.elevated)
                        .padding(horizontal=Paper.gutter,vertical=16.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)
                ){
                    if(markedList.isEmpty()){
                        Text(
                            "点选 3D 肌肉 · 可多选",
                            style=Paper.caption.copy(fontSize=13.sp),
                            color=Paper.muted
                        )
                    } else {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement=Arrangement.spacedBy(8.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            markedList.forEach { part->
                                val name=nodes[part.id]?.zh ?: "#${part.id}"
                                val dotColor=if(part.role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                                Row(
                                    Modifier.heightIn(min=40.dp).clip(Paper.pill)
                                        .background(Paper.canvas)
                                        .clickable{ togglePartRole(part.id) }
                                        .padding(start=12.dp,end=4.dp),
                                    verticalAlignment=Alignment.CenterVertically
                                ){
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "$name · ${if(part.role==PartRole.COMPENSATING)"代偿" else "不适"} ⇄",
                                        style=Paper.caption.copy(fontSize=12.5.sp),
                                        color=Paper.ink
                                    )
                                    Box(
                                        Modifier.size(34.dp).clickable{
                                            markedList=markedList.filterNot{it.id==part.id}
                                            if(lastPickedId==part.id) lastPickedId=markedList.lastOrNull()?.id
                                        },
                                        contentAlignment=Alignment.Center
                                    ){
                                        Text("×",style=Paper.label,color=Paper.muted)
                                    }
                                }
                            }
                        }
                    }
                    if(message.isNotEmpty()){
                        Text(message,style=Paper.caption,color=Paper.warning)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                        OutlineAction("跳过选点",modifier=Modifier.weight(0.85f),fillWidth=true,visualHeight=52.dp){
                            currentStep=CoachStep.DESCRIBE
                        }
                        PrimaryAction(
                            text=if(markedList.isEmpty())"下一步 · 描述感受 ›" else "下一步 (${markedList.size}) ›",
                            modifier=Modifier.weight(1.35f)
                        ){
                            currentStep=CoachStep.DESCRIBE
                        }
                    }
                }
            }

            CoachStep.DESCRIBE -> {
                TopBar(e.zh,"补充感受",back={
                    if(!busy) currentStep=CoachStep.PICK_3D
                },trailing={ StepIndicator(step=1) })
                if(hasRedFlag){
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Paper.warnFill)
                            .padding(horizontal=14.dp,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Paper.warning))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "检测到急痛/麻木/拉伤等安全信号：提交后将优先展示停练提醒及客观解剖结构参考。",
                            style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
                            color=Paper.warning
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)){
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=10.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)
                    ){
                        // 3D picked summary card
                        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(14.dp)){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(
                                    if(markedList.isEmpty())"未标记 3D 部位" else "已标出 ${markedList.size} 处部位",
                                    style=Paper.subtitle,
                                    modifier=Modifier.weight(1f)
                                )
                                QuietAction(if(markedList.isEmpty())"去 3D 标点 ›" else "修改 ›",color=Paper.positive,align=Alignment.CenterEnd){
                                    if(!busy) currentStep=CoachStep.PICK_3D
                                }
                            }
                            if(markedList.isNotEmpty()){
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                                ){
                                    markedList.forEach { part->
                                        val name=nodes[part.id]?.zh ?: "#${part.id}"
                                        val dotColor=if(part.role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                                        Row(
                                            Modifier.clip(Paper.pill).background(Paper.canvas)
                                                .clickable{ if(!busy) togglePartRole(part.id) }
                                                .padding(horizontal=11.dp,vertical=6.dp),
                                            verticalAlignment=Alignment.CenterVertically
                                        ){
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                            Spacer(Modifier.width(6.dp))
                                            Text("$name · ${part.role.label}",style=Paper.caption,color=Paper.ink)
                                        }
                                    }
                                }
                            } else {
                                Text("目标主练肌：$primeSummary",style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=2.dp))
                            }
                        }

                        if(fault!=null){
                            StudioCard(
                                modifier=Modifier.fillMaxWidth(),
                                containerColor=Paper.tint,
                                contentPadding=PaddingValues(14.dp),
                                elevation=0.dp
                            ){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Text("带入自查 · ${fault.label}",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive,modifier=Modifier.weight(1f))
                                    QuietAction("取消关联",color=Paper.muted,align=Alignment.CenterEnd){ if(!busy) stepIndex=null }
                                }
                                Text(fault.why,style=Paper.caption,color=Paper.ink,modifier=Modifier.padding(top=4.dp))
                            }
                        }

                        // Unified symptom tags + note input inside ONE cohesive card
                        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(16.dp)){
                            Text("描述感受",style=Paper.subtitle,color=Paper.ink)
                            Spacer(Modifier.height(10.dp))
                            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                listOf("目标肌没感觉","这里在抢发力代偿","发紧或轻微卡顿","手臂/下背先力竭").chunked(2).forEach { row->
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        row.forEach { tag->
                                            val chosen=tag in tags
                                            Box(
                                                Modifier.weight(1f).heightIn(min=46.dp)
                                                    .clip(RoundedCornerShape(13.dp))
                                                    .background(if(chosen) Paper.action else Paper.inset)
                                                    .clickable{ if(!busy) tags=if(chosen) tags-tag else tags+tag }
                                                    .padding(horizontal=10.dp,vertical=11.dp),
                                                contentAlignment=Alignment.Center
                                            ){
                                                Text(
                                                    tag,
                                                    style=Paper.label.copy(fontSize=13.sp,fontWeight=if(chosen) FontWeight.SemiBold else FontWeight.Normal),
                                                    color=if(chosen) Paper.onAction else Paper.ink,
                                                    maxLines=1,
                                                    overflow=TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(8.dp)
                            ){
                                Box(Modifier.weight(1f)){
                                    Field(note,"补充细节，如：下放底端肩前侧发紧"){ if(!busy) note=it.take(500) }
                                }
                                VoiceButton(enabled=!busy,onClick=::launchSpeech)
                            }
                        }

                        if(message.isNotEmpty()){
                            Text(message,style=Paper.caption,color=Paper.warning)
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().background(Paper.canvas)
                        .padding(horizontal=Paper.gutter,vertical=10.dp),
                    verticalArrangement=Arrangement.spacedBy(6.dp)
                ){
                    // Compact web search preference row right above submit CTA
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal=4.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text("联网检索",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if(enableWebSearch)"教材 + 网页" else "仅本地教材",
                            style=Paper.caption,
                            color=Paper.muted,
                            modifier=Modifier.weight(1f)
                        )
                        CompactToggle(
                            checked=enableWebSearch,
                            onCheckedChange={ if(!busy) enableWebSearch=it },
                            enabled=!busy,
                            contentDescription="联网检索"
                        )
                    }
                    PrimaryAction(
                        text=if(busy) (if(enableWebSearch)"检索教材与联网分析中…" else "解剖分析中…") else "AI 解剖分析与改法",
                        modifier=Modifier.fillMaxWidth(),
                        ink=true,
                        enabled=!busy
                    ){ submit(isFollowup=false) }
                    val openCoach=LocalCoach.current
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        QuietAction("仅查本机教材",color=Paper.ink,align=Alignment.Center,modifier=Modifier.weight(1f)){
                            if(!busy){
                                answer=localFallback("")
                                resultFocusId=null
                                stageInResult=true
                                sourcesExpanded=false
                                reset++
                                currentStep=CoachStep.RESULT
                                scrollToTop(scope,scroll)
                            }
                        }
                        VerticalRule(16.dp)
                        QuietAction("跨全书自由提问 ›",color=Paper.muted,align=Alignment.Center,modifier=Modifier.weight(1f)){
                            if(!busy) openCoach("ask:"+e.zh)
                        }
                    }
                }
            }

            CoachStep.RESULT -> {
                val res=answer
                if(res==null){
                    currentStep=CoachStep.DESCRIBE
                    return@Column
                }
                TopBar(e.zh,primeSummary,back)
                if(stageInResult){
                    Box(Modifier.fillMaxWidth().fillMaxHeight(.28f).clipToBounds()){
                        AnatomyStage(
                            exercise=display,
                            sex=sex,
                            nodes=nodes,
                            selected=resultFocusId,
                            error=res.compare,
                            peel=false,
                            reset=reset,
                            flip=flip,
                            autoReveal=true,
                            progress=0f,
                            onPick={ id-> resultFocusId=if(resultFocusId==id) null else id },
                            onAnimation={},
                            overlay={},
                            preview={ Text("载入 3D",style=Paper.caption,color=Paper.muted) },
                            markedCompensating=compensatingSet,
                            markedDiscomfort=discomfortSet
                        )
                        Row(
                            Modifier.align(Alignment.TopStart).padding(8.dp)
                                .shadow(if(Paper.dark) 0.dp else 6.dp,Paper.pill,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                                .clip(Paper.pill)
                                .background(Paper.elevated.copy(alpha=.92f))
                                .padding(horizontal=10.dp,vertical=5.dp),
                            horizontalArrangement=Arrangement.spacedBy(8.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            LegendDot(Paper.positive,"目标")
                            if(compensatingSet.isNotEmpty() || res.compare) LegendDot(Paper.warning,"代偿")
                            if(discomfortSet.isNotEmpty()) LegendDot(Paper.assist,"不适")
                        }
                        Row(Modifier.align(Alignment.TopEnd).padding(6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            StageToolChip("转面",false){ flip++ }
                            StageToolChip("复位",false){ resultFocusId=null; reset++ }
                        }
                        resultFocusId?.let{nodes[it]?.zh}?.let { name->
                            Text(
                                name,
                                style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                                color=Paper.onAction,
                                modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                                    .clip(Paper.pill).background(Paper.action).padding(horizontal=14.dp,vertical=6.dp)
                            )
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)){
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=12.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)
                    ){
                        // Mode badge + 3D toggle
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(7.dp).clip(CircleShape).background(if(res.stop) Paper.warning else if(res.webSearchUsed) Paper.positive else Paper.brass))
                            Spacer(Modifier.width(7.dp))
                            Text(res.mode,style=Paper.micro,color=Paper.muted,modifier=Modifier.weight(1f))
                            QuietAction(if(stageInResult)"收起 3D" else "展开 3D",color=Paper.muted,align=Alignment.CenterEnd){
                                stageInResult=!stageInResult
                            }
                        }

                        // Graded Red-Flag Alert Banner (pinned at top; never gives training cues)
                        if(res.stop){
                            StudioCard(modifier=Modifier.fillMaxWidth(),containerColor=Paper.warning,elevation=0.dp){
                                Text("停止训练 · 安全警示",style=Paper.title,color=Color.White)
                                Spacer(Modifier.height(6.dp))
                                Text(res.safetyAlert.orEmpty(),style=Paper.label.copy(fontSize=15.sp,lineHeight=23.sp),color=Color.White)
                            }
                        }

                        // Biomechanics cause / anatomical structure explanation card
                        StudioCard(modifier=Modifier.fillMaxWidth()){
                            Text(
                                if(res.stop)"可能涉及的解剖结构与就医参考" else "为什么会这样 · 解剖力学原因",
                                style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                color=if(res.stop) Paper.warning else Paper.positive
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                res.reason,
                                style=Paper.label.copy(fontSize=14.5.sp,lineHeight=23.sp),
                                color=Paper.ink
                            )
                        }

                        // Actionable next-set cues card (strictly omitted in red-flag mode)
                        if(!res.stop && res.cues.isNotEmpty()){
                            StudioCard(modifier=Modifier.fillMaxWidth()){
                                Text("下一组立刻怎么调",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                Spacer(Modifier.height(4.dp))
                                res.cues.forEachIndexed { idx,cue->
                                    if(idx>0) Rule()
                                    Row(Modifier.fillMaxWidth().padding(vertical=10.dp)){
                                        Text(
                                            "0${idx+1}",
                                            style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),
                                            color=Paper.positive,
                                            modifier=Modifier.width(28.dp).alignByBaseline()
                                        )
                                        Text(
                                            cue,
                                            style=Paper.subtitle.copy(fontSize=16.sp,lineHeight=24.sp),
                                            color=Paper.ink,
                                            modifier=Modifier.weight(1f).alignByBaseline()
                                        )
                                    }
                                }
                            }
                        }

                        // Interactive 3D target vs marked muscles comparison card
                        val compDisplayIds=if(compensatingSet.isNotEmpty() || discomfortSet.isNotEmpty()){
                            (compensatingSet+discomfortSet).toList()
                        } else res.compensatingIds.ifEmpty{ if(res.compare) binding.compensation else emptyList() }
                        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(6.dp)){
                            val primeActive=resultFocusId!=null && resultFocusId in binding.prime
                            val compActive=resultFocusId!=null && resultFocusId in compDisplayIds
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
                                Column(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if(primeActive) Paper.tint else Color.Transparent)
                                        .clickable{
                                            resultFocusId=binding.prime.firstOrNull(); reset++; stageInResult=true
                                            scrollToTop(scope,scroll)
                                        }.padding(12.dp)
                                ){
                                    LegendDot(Paper.positive,"目标主练肌")
                                    Text(
                                        nodes.summary(binding.prime)+" ›",
                                        style=Paper.subtitle.copy(fontSize=14.sp),
                                        color=Paper.ink,
                                        modifier=Modifier.padding(top=5.dp)
                                    )
                                }
                                if(compDisplayIds.isNotEmpty()){
                                    Box(Modifier.padding(vertical=10.dp).width(0.75.dp).fillMaxHeight().background(Paper.rule))
                                    Column(
                                        Modifier.weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if(compActive) Paper.warnFill else Color.Transparent)
                                            .clickable{
                                                resultFocusId=compDisplayIds.firstOrNull(); reset++; stageInResult=true
                                                scrollToTop(scope,scroll)
                                            }.padding(12.dp)
                                    ){
                                        val compColor=if(discomfortSet.isNotEmpty() && compensatingSet.isEmpty()) Paper.assist else Paper.warning
                                        val compLabel=when {
                                            res.stop -> "标记受累部位"
                                            discomfortSet.isNotEmpty() && compensatingSet.isEmpty() -> "紧绷/不适部位"
                                            else -> "发力/代偿部位"
                                        }
                                        LegendDot(compColor,compLabel)
                                        Text(
                                            nodes.summary(compDisplayIds.filter{it in nodes})+" ›",
                                            style=Paper.subtitle.copy(fontSize=14.sp),
                                            color=Paper.ink,
                                            modifier=Modifier.padding(top=5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Collapsible dual-column references card
                        if(res.citations.isNotEmpty() || res.webSources.isNotEmpty()){
                            val summaryParts=buildList {
                                if(res.citations.isNotEmpty()) add("${res.citations.size} 条教材依据")
                                if(res.webSources.isNotEmpty()) add("${res.webSources.size} 条联网解剖资料")
                            }.joinToString(" · ")
                            StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{ sourcesExpanded=!sourcesExpanded },
                                    verticalAlignment=Alignment.CenterVertically
                                ){
                                    Text("参考出处 · $summaryParts",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted,modifier=Modifier.weight(1f))
                                    Text(if(sourcesExpanded)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                }
                                if(sourcesExpanded){
                                    if(res.citations.isNotEmpty()){
                                        Text("本地教材库",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive,modifier=Modifier.padding(top=4.dp))
                                        res.citations.forEach { cit->
                                            val cleanSrc=cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub")
                                            Column(Modifier.padding(top=6.dp,bottom=6.dp)){
                                                Text(
                                                    listOf(cleanSrc,cit.locator,cit.section).filter{it.isNotBlank()}.joinToString(" · "),
                                                    style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                                    color=Paper.brass
                                                )
                                                Text(cit.excerpt,style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),color=Paper.ink)
                                            }
                                        }
                                    }
                                    if(res.webSources.isNotEmpty()){
                                        if(res.citations.isNotEmpty()) Rule()
                                        Text("DeepSeek 联网检索",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive,modifier=Modifier.padding(top=8.dp))
                                        res.webSources.forEach { web->
                                            Column(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                                    .clickable{
                                                        runCatching {
                                                            ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(web.url)))
                                                        }
                                                    }
                                                    .padding(vertical=6.dp)
                                            ){
                                                Text(
                                                    web.title,
                                                    style=Paper.label.copy(fontSize=13.5.sp,fontWeight=FontWeight.SemiBold),
                                                    color=Paper.ink
                                                )
                                                if(web.domain.isNotBlank()){
                                                    Text(web.domain+" ↗",style=Paper.micro,color=Paper.positive,modifier=Modifier.padding(top=2.dp))
                                                }
                                                if(web.snippet.isNotBlank()){
                                                    Text(web.snippet,style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.muted,modifier=Modifier.padding(top=3.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Inline follow-up dialogue composer
                        if(!res.stop && followOpen){
                            StudioCard(modifier=Modifier.fillMaxWidth()){
                                if(res.question.isNotBlank()){
                                    Text(res.question,style=Paper.subtitle)
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                                ){
                                    Box(Modifier.weight(1f)){
                                        Field(feedback,"说一下刚试完的感觉，或还想问什么"){ if(!busy) feedback=it.take(500) }
                                    }
                                    VoiceButton(enabled=!busy,onClick=::launchSpeech)
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                                    OutlineAction("取消",modifier=Modifier.weight(0.8f),fillWidth=true,visualHeight=48.dp){ if(!busy) followOpen=false }
                                    PrimaryAction(
                                        if(busy)"分析中…" else "提交追问",
                                        modifier=Modifier.weight(1.4f),
                                        ink=true,
                                        enabled=!busy
                                    ){ submit(isFollowup=true) }
                                }
                            }
                        }
                    }
                }
                // Result bottom bar
                Column(
                    Modifier.fillMaxWidth().background(Paper.canvas)
                        .padding(horizontal=Paper.gutter,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(2.dp)
                ){
                    if(res.stop){
                        PrimaryAction("我知道了 · 返回",Modifier.fillMaxWidth(),onClick=back)
                        QuietAction("修改部位或重新描述",color=Paper.muted,align=Alignment.Center,modifier=Modifier.fillMaxWidth()){
                            currentStep=CoachStep.DESCRIBE
                        }
                    } else if(saved){
                        PrimaryAction("回到下一组",Modifier.fillMaxWidth(),onClick=back)
                        QuietAction("已存入我的动作口令 · 撤销",color=Paper.muted,align=Alignment.Center,modifier=Modifier.fillMaxWidth()){
                            if(!redFlag(undo)){
                                t.book.save(e.fig,undo)
                                t.note(e.fig,undo)
                                saved=false
                            }
                        }
                    } else {
                        PrimaryAction(
                            "试了一组 · 有效（存为口令）",
                            Modifier.fillMaxWidth(),
                            enabled=res.cues.isNotEmpty() && !redFlag(res.cues.joinToString(" "))
                        ){
                            val cue=res.cues.joinToString(" · ")
                            undo=t.book.note(e.fig)
                            t.book.save(e.fig,cue)
                            t.note(e.fig,cue)
                            saved=true
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            if(res.previous!=null){
                                QuietAction(
                                    if(followOpen)"收起追问" else "还是不对 · 继续追问",
                                    color=Paper.ink,
                                    align=Alignment.Center,
                                    modifier=Modifier.weight(1f)
                                ){
                                    followOpen=!followOpen
                                    if(followOpen) scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                                }
                                VerticalRule(18.dp)
                            }
                            QuietAction("重选 3D 部位",color=Paper.muted,align=Alignment.Center,modifier=Modifier.weight(1f)){
                                followOpen=false
                                currentStep=CoachStep.PICK_3D
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable private fun StepIndicator(step:Int){
    Row(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
        repeat(2){ i->
            Box(
                Modifier.width(if(i==step) 22.dp else 10.dp).height(5.dp)
                    .clip(Paper.pill)
                    .background(if(i<=step) Paper.ink else Paper.strong)
            )
        }
    }
}

@Composable private fun LegendDot(color:Color,label:String){
    Row(verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label,style=Paper.caption.copy(fontSize=11.sp),color=Paper.ink)
    }
}

@Composable private fun StageToolChip(text:String,active:Boolean,onClick:()->Unit){
    Box(Modifier.heightIn(min=44.dp).clickable(onClick=onClick),contentAlignment=Alignment.Center){
        Box(
            Modifier.height(32.dp)
                .then(
                    if(!active && !Paper.dark) Modifier.shadow(
                        elevation=6.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    ) else Modifier
                )
                .clip(Paper.pill)
                .background(if(active) Paper.action else Paper.elevated.copy(alpha=.94f))
                .padding(horizontal=12.dp),
            contentAlignment=Alignment.Center
        ){
            Text(text,style=Paper.caption.copy(fontWeight=if(active) FontWeight.SemiBold else FontWeight.Normal),color=if(active) Paper.onAction else Paper.ink)
        }
    }
}

@Composable private fun VoiceButton(enabled:Boolean,onClick:()->Unit){
    Row(
        Modifier.height(48.dp).clip(Paper.pill).background(Paper.inset)
            .clickable(enabled=enabled,onClick=onClick)
            .padding(horizontal=14.dp),
        verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)
    ){
        Canvas(Modifier.size(16.dp)){
            val sw=1.5.dp.toPx()
            val c=Paper.ink
            drawRoundRect(c,Offset(size.width*.32f,size.height*.1f),
                Size(size.width*.36f,size.height*.48f),CornerRadius(size.width*.18f),style=Stroke(sw))
            drawArc(c,0f,180f,false,Offset(size.width*.18f,size.height*.32f),
                Size(size.width*.64f,size.height*.44f),style=Stroke(sw))
            drawLine(c,Offset(size.width*.5f,size.height*.76f),Offset(size.width*.5f,size.height*.94f),sw,StrokeCap.Round)
        }
        Text("语音",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
    }
}

private fun scrollToTop(scope:CoroutineScope,scroll:ScrollState){scope.launch{scroll.scrollTo(0)}}
