package com.zane.workout.featurecoach

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
        } else {
            if(markedList.size>=6){
                message="最多同时标出 6 个部位"
                return
            }
            markedList=markedList+MarkedPart(id,activeRole)
            lastPickedId=id
            message=""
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

    Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()){
        when(currentStep){
            CoachStep.PICK_3D -> {
                TopBar(e.zh,"01 / 02 · 点选感受部位",back)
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
                            .background(Paper.canvas.copy(alpha=.86f),Paper.corner)
                            .border(1.dp,Paper.rule,Paper.corner)
                            .padding(horizontal=9.dp,vertical=5.dp),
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
                    // Bottom-center role toggle pill floating above tray
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom=12.dp)
                            .clip(Paper.corner)
                            .background(Paper.elevated.copy(alpha=.94f))
                            .border(1.dp,Paper.strong,Paper.corner)
                            .padding(4.dp),
                        horizontalArrangement=Arrangement.spacedBy(4.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        PartRole.entries.forEach { role->
                            val active=activeRole==role
                            val dotColor=if(role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                            Row(
                                Modifier.heightIn(min=40.dp).clip(Paper.corner)
                                    .background(if(active) Paper.action else Color.Transparent)
                                    .clickable{ activeRole=role }
                                    .padding(horizontal=12.dp,vertical=8.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Box(Modifier.size(7.dp).background(dotColor))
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
                Rule(true)
                // Bottom tray: selected muscles + wizard navigation
                Column(
                    Modifier.fillMaxWidth().background(Paper.elevated)
                        .padding(horizontal=Paper.gutter,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)
                ){
                    if(markedList.isEmpty()){
                        Text(
                            "直接在 3D 模型上点击抢发力或不舒服的肌肉（可多选，深层肌群可点右上角「剥离浅层」）。",
                            style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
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
                                    Modifier.heightIn(min=40.dp).clip(Paper.corner)
                                        .background(Paper.canvas)
                                        .border(1.dp,dotColor.copy(alpha=.55f),Paper.corner)
                                        .clickable{ togglePartRole(part.id) }
                                        .padding(start=10.dp,end=4.dp),
                                    verticalAlignment=Alignment.CenterVertically
                                ){
                                    Box(Modifier.size(6.dp).background(dotColor))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "$name · ${if(part.role==PartRole.COMPENSATING)"代偿" else "不适"}",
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
                        Text("轻点下方标签可切换「代偿 / 不适」",style=Paper.micro,color=Paper.tick)
                    }
                    if(message.isNotEmpty()){
                        Text(message,style=Paper.caption,color=Paper.warning)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        OutlineAction("跳过选点",modifier=Modifier.weight(0.9f),fillWidth=true){
                            currentStep=CoachStep.DESCRIBE
                        }
                        PrimaryAction(
                            text=if(markedList.isEmpty())"下一步 · 描述感受 ›" else "下一步 (${markedList.size}) ›",
                            modifier=Modifier.weight(1.3f)
                        ){
                            currentStep=CoachStep.DESCRIBE
                        }
                    }
                }
            }

            CoachStep.DESCRIBE -> {
                TopBar(e.zh,"02 / 02 · 补充感受",back={
                    if(!busy) currentStep=CoachStep.PICK_3D
                })
                if(hasRedFlag){
                    Row(
                        Modifier.fillMaxWidth().background(Paper.warnFill)
                            .padding(horizontal=Paper.gutter,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Box(Modifier.width(2.5.dp).height(26.dp).background(Paper.warning))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "检测到急痛/麻木/拉伤等安全信号：提交后将优先展示停练提醒及客观解剖结构参考，不给出继续训练口令。",
                            style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),
                            color=Paper.warning
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)){
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=14.dp),
                        verticalArrangement=Arrangement.spacedBy(14.dp)
                    ){
                        // 3D picked summary strip
                        Column(
                            Modifier.fillMaxWidth().clip(Paper.corner)
                                .background(Paper.elevated)
                                .border(1.dp,Paper.rule,Paper.corner)
                                .padding(12.dp),
                            verticalArrangement=Arrangement.spacedBy(8.dp)
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(
                                    if(markedList.isEmpty())"未标记 3D 部位" else "已在 3D 标出 ${markedList.size} 处部位",
                                    style=Paper.subtitle,
                                    modifier=Modifier.weight(1f)
                                )
                                QuietAction(if(markedList.isEmpty())"去 3D 标点 ›" else "修改 3D ›",color=Paper.positive,align=Alignment.CenterEnd){
                                    if(!busy) currentStep=CoachStep.PICK_3D
                                }
                            }
                            if(markedList.isNotEmpty()){
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                                ){
                                    markedList.forEach { part->
                                        val name=nodes[part.id]?.zh ?: "#${part.id}"
                                        val dotColor=if(part.role==PartRole.COMPENSATING) Paper.warning else Paper.assist
                                        Row(
                                            Modifier.clip(Paper.corner).background(Paper.canvas)
                                                .border(1.dp,dotColor.copy(alpha=.45f),Paper.corner)
                                                .clickable{ if(!busy) togglePartRole(part.id) }
                                                .padding(horizontal=9.dp,vertical=6.dp),
                                            verticalAlignment=Alignment.CenterVertically
                                        ){
                                            Box(Modifier.size(6.dp).background(dotColor))
                                            Spacer(Modifier.width(6.dp))
                                            Text("$name · ${part.role.label}",style=Paper.caption,color=Paper.ink)
                                        }
                                    }
                                }
                            } else {
                                Text("目标主练肌：$primeSummary",style=Paper.caption,color=Paper.muted)
                            }
                        }

                        if(fault!=null){
                            Column(
                                Modifier.fillMaxWidth().border(1.dp,Paper.rule,Paper.corner)
                                    .background(Paper.tint).padding(12.dp),
                                verticalArrangement=Arrangement.spacedBy(4.dp)
                            ){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Text("带入自查 · ${fault.label}",style=Paper.caption,color=Paper.positive,modifier=Modifier.weight(1f))
                                    QuietAction("取消关联",color=Paper.muted,align=Alignment.CenterEnd){ if(!busy) stepIndex=null }
                                }
                                Text(fault.why,style=Paper.caption,color=Paper.ink)
                            }
                        }

                        // Quick symptom tags (no dead-end lockouts)
                        Text("补充感受（可多选）",style=Paper.subtitle)
                        Column(Modifier.fillMaxWidth().clip(Paper.corner).border(1.dp,Paper.strong,Paper.corner)){
                            listOf("目标肌没感觉","这里在抢发力代偿","发紧或轻微卡顿","手臂/下背先力竭").chunked(2).forEachIndexed { rIdx,row->
                                if(rIdx>0) Rule()
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
                                    row.forEachIndexed { cIdx,tag->
                                        if(cIdx>0) Box(Modifier.width(1.dp).fillMaxHeight().background(Paper.rule))
                                        val chosen=tag in tags
                                        Box(
                                            Modifier.weight(1f).heightIn(min=50.dp)
                                                .background(if(chosen) Paper.action else Paper.elevated)
                                                .clickable{
                                                    if(!busy) tags=if(chosen) tags-tag else tags+tag
                                                }.padding(horizontal=10.dp),
                                            contentAlignment=Alignment.Center
                                        ){
                                            Text(
                                                tag,
                                                style=Paper.label.copy(fontSize=13.5.sp,fontWeight=if(chosen)FontWeight.SemiBold else FontWeight.Normal),
                                                color=if(chosen) Paper.onAction else Paper.ink,
                                                maxLines=1,
                                                overflow=TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Voice + text note
                        Text("一句话补充（动作角度、重量或具体感受）",style=Paper.subtitle)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)
                        ){
                            Box(Modifier.weight(1f)){
                                Field(note,"例如：下放到底端时肩前侧发紧、胸没感觉"){ if(!busy) note=it.take(500) }
                            }
                            VoiceButton(enabled=!busy,onClick=::launchSpeech)
                        }

                        Rule()
                        // Web search quick toggle
                        Row(
                            Modifier.fillMaxWidth().heightIn(min=52.dp)
                                .clickable(enabled=!busy){ enableWebSearch=!enableWebSearch }
                                .padding(vertical=4.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            Column(Modifier.weight(1f)){
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.size(7.dp).background(if(enableWebSearch) Paper.positive else Paper.tick))
                                    Spacer(Modifier.width(8.dp))
                                    Text("DeepSeek 联网检索权威解剖资料",style=Paper.label,color=Paper.ink)
                                }
                                Text(
                                    if(enableWebSearch)"并发检索本地 9 本教材 + 权威解剖网页（约 4–8 秒）"
                                    else "已关闭联网，仅用本地 9 本教材分析（更快）",
                                    style=Paper.caption,
                                    color=Paper.muted,
                                    modifier=Modifier.padding(start=15.dp,top=2.dp)
                                )
                            }
                            Box(
                                Modifier.clip(Paper.corner)
                                    .background(if(enableWebSearch) Paper.positive else Paper.inset)
                                    .border(1.dp,if(enableWebSearch) Paper.positive else Paper.strong,Paper.corner)
                                    .padding(horizontal=10.dp,vertical=6.dp)
                            ){
                                Text(
                                    if(enableWebSearch)"已开" else "已关",
                                    style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                    color=if(enableWebSearch) Color(0xFFFBF8F3) else Paper.muted
                                )
                            }
                        }

                        if(message.isNotEmpty()){
                            Text(message,style=Paper.caption,color=Paper.warning)
                        }
                    }
                }
                Rule(true)
                Column(
                    Modifier.fillMaxWidth().background(Paper.elevated)
                        .padding(horizontal=Paper.gutter,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(4.dp)
                ){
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
                                .background(Paper.canvas.copy(alpha=.84f),Paper.corner)
                                .padding(horizontal=8.dp,vertical=4.dp),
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
                                style=Paper.caption.copy(fontSize=13.sp),
                                color=Paper.onAction,
                                modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                                    .background(Paper.action,Paper.corner).padding(horizontal=10.dp,vertical=5.dp)
                            )
                        }
                    }
                    Rule()
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)){
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=14.dp),
                        verticalArrangement=Arrangement.spacedBy(14.dp)
                    ){
                        // Mode badge + 3D toggle
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(6.dp).background(if(res.stop) Paper.warning else if(res.webSearchUsed) Paper.positive else Paper.brass))
                            Spacer(Modifier.width(7.dp))
                            Text(res.mode,style=Paper.micro,color=Paper.muted,modifier=Modifier.weight(1f))
                            QuietAction(if(stageInResult)"收起 3D" else "展开 3D",color=Paper.muted,align=Alignment.CenterEnd){
                                stageInResult=!stageInResult
                            }
                        }

                        // Graded Red-Flag Alert Banner (pinned at top; never gives training cues)
                        if(res.stop){
                            Column(
                                Modifier.fillMaxWidth().background(Paper.warning,Paper.corner).padding(16.dp),
                                verticalArrangement=Arrangement.spacedBy(6.dp)
                            ){
                                Text("停止训练 · 安全警示",style=Paper.subtitle,color=Color(0xFFFBF8F3))
                                Text(res.safetyAlert.orEmpty(),style=Paper.label.copy(fontSize=15.sp,lineHeight=23.sp),color=Color(0xFFFBF8F3))
                            }
                        }

                        // Biomechanics cause / anatomical structure explanation (always expanded)
                        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(
                                if(res.stop)"可能涉及的解剖结构与就医参考" else "为什么会这样 · 解剖力学原因",
                                style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                color=if(res.stop) Paper.warning else Paper.positive
                            )
                            Row(Modifier.fillMaxWidth()){
                                Box(
                                    Modifier.width(2.5.dp).heightIn(min=42.dp)
                                        .background(if(res.stop) Paper.warning else Paper.brass)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    res.reason,
                                    style=Paper.label.copy(fontSize=14.5.sp,lineHeight=23.sp),
                                    color=Paper.ink,
                                    modifier=Modifier.weight(1f)
                                )
                            }
                        }

                        // Actionable next-set cues (strictly omitted in red-flag mode)
                        if(!res.stop && res.cues.isNotEmpty()){
                            Rule()
                            Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                                Text("下一组立刻怎么调",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                res.cues.forEachIndexed { idx,cue->
                                    if(idx>0) Rule()
                                    Row(Modifier.fillMaxWidth().padding(vertical=10.dp)){
                                        Text(
                                            "0${idx+1}",
                                            style=Paper.micro,
                                            color=Paper.brass,
                                            modifier=Modifier.width(28.dp).alignByBaseline()
                                        )
                                        Text(
                                            cue,
                                            style=Paper.title.copy(fontSize=17.5.sp,lineHeight=25.sp),
                                            color=Paper.ink,
                                            modifier=Modifier.weight(1f).alignByBaseline()
                                        )
                                    }
                                }
                            }
                        }

                        // Interactive 3D target vs marked muscles comparison bar
                        val compDisplayIds=if(compensatingSet.isNotEmpty() || discomfortSet.isNotEmpty()){
                            (compensatingSet+discomfortSet).toList()
                        } else res.compensatingIds.ifEmpty{ if(res.compare) binding.compensation else emptyList() }
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(Paper.corner)
                                .background(Paper.elevated).border(1.dp,Paper.rule,Paper.corner)
                        ){
                            Column(
                                Modifier.weight(1f).clickable{
                                    resultFocusId=binding.prime.firstOrNull(); reset++; stageInResult=true
                                }.padding(12.dp)
                            ){
                                LegendDot(Paper.positive,"目标主练肌")
                                Text(
                                    nodes.summary(binding.prime)+" ›",
                                    style=Paper.label,
                                    color=Paper.ink,
                                    modifier=Modifier.padding(top=4.dp)
                                )
                            }
                            if(compDisplayIds.isNotEmpty()){
                                Box(Modifier.width(1.dp).fillMaxHeight().background(Paper.rule))
                                Column(
                                    Modifier.weight(1f).clickable{
                                        resultFocusId=compDisplayIds.firstOrNull(); reset++; stageInResult=true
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
                                        style=Paper.label,
                                        color=Paper.ink,
                                        modifier=Modifier.padding(top=4.dp)
                                    )
                                }
                            }
                        }

                        // Collapsible dual-column references (Textbooks vs Web Search)
                        if(res.citations.isNotEmpty() || res.webSources.isNotEmpty()){
                            Rule()
                            val summaryParts=buildList {
                                if(res.citations.isNotEmpty()) add("${res.citations.size} 条教材依据")
                                if(res.webSources.isNotEmpty()) add("${res.webSources.size} 条联网解剖资料")
                            }.joinToString(" · ")
                            Row(
                                Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{ sourcesExpanded=!sourcesExpanded },
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Text("参考出处 · $summaryParts",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted,modifier=Modifier.weight(1f))
                                Text(if(sourcesExpanded)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontSize=13.sp),color=Paper.ink)
                            }
                            if(sourcesExpanded){
                                if(res.citations.isNotEmpty()){
                                    Text("本地教材库",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                                    res.citations.forEach { cit->
                                        val cleanSrc=cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub")
                                        Column(Modifier.padding(top=4.dp,bottom=6.dp)){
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
                                    Text("DeepSeek 联网检索",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                                    res.webSources.forEach { web->
                                        Column(
                                            Modifier.fillMaxWidth().clip(Paper.corner)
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

                        // Inline follow-up dialogue composer
                        if(!res.stop && followOpen){
                            Rule()
                            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                if(res.question.isNotBlank()){
                                    Text(res.question,style=Paper.subtitle)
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
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                    OutlineAction("取消",modifier=Modifier.weight(0.8f),fillWidth=true){ if(!busy) followOpen=false }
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
                Rule(true)
                // Result bottom bar
                Column(
                    Modifier.fillMaxWidth().background(Paper.elevated)
                        .padding(horizontal=Paper.gutter,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(4.dp)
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

@Composable private fun LegendDot(color:Color,label:String){
    Row(verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(6.dp).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label,style=Paper.caption.copy(fontSize=11.sp),color=Paper.ink)
    }
}

@Composable private fun StageToolChip(text:String,active:Boolean,onClick:()->Unit){
    Box(Modifier.heightIn(min=44.dp).clickable(onClick=onClick),contentAlignment=Alignment.Center){
        Box(
            Modifier.height(30.dp).clip(Paper.corner)
                .background(if(active) Paper.action else Paper.elevated.copy(alpha=.92f))
                .border(1.dp,if(active) Paper.action else Paper.rule,Paper.corner)
                .padding(horizontal=10.dp),
            contentAlignment=Alignment.Center
        ){
            Text(text,style=Paper.caption,color=if(active) Paper.onAction else Paper.ink)
        }
    }
}

@Composable private fun VoiceButton(enabled:Boolean,onClick:()->Unit){
    Row(
        Modifier.height(48.dp).clip(Paper.corner).background(Paper.elevated)
            .border(1.dp,Paper.strong,Paper.corner).clickable(enabled=enabled,onClick=onClick)
            .padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)
    ){
        Canvas(Modifier.size(16.dp)){
            val sw=1.4.dp.toPx()
            val c=Paper.ink
            drawRoundRect(c,Offset(size.width*.32f,size.height*.1f),
                Size(size.width*.36f,size.height*.48f),CornerRadius(size.width*.18f),style=Stroke(sw))
            drawArc(c,0f,180f,false,Offset(size.width*.18f,size.height*.32f),
                Size(size.width*.64f,size.height*.44f),style=Stroke(sw))
            drawLine(c,Offset(size.width*.5f,size.height*.76f),Offset(size.width*.5f,size.height*.94f),sw,StrokeCap.Round)
        }
        Text("语音",style=Paper.caption.copy(fontSize=13.sp),color=Paper.ink)
    }
}

private fun scrollToTop(scope:CoroutineScope,scroll:ScrollState){scope.launch{scroll.scrollTo(0)}}
