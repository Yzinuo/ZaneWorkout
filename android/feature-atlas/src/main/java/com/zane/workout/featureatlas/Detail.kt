package com.zane.workout.featureatlas

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coreanatomy3d.*
import kotlin.math.*

internal object LessonPhaseSync {
    fun progressForStep(index:Int, count:Int):Float {
        if(count<=1) return 0f
        val clamped=index.coerceIn(0,count-1)
        return (clamped.toFloat()/(count-1).toFloat())*0.92f
    }
    fun stepForProgress(progress:Float, count:Int):Int {
        if(count<=1) return 0
        val normalized=(progress.coerceIn(0f,1f)/0.92f).coerceIn(0f,1f)
        return round(normalized*(count-1)).toInt().coerceIn(0,count-1)
    }
}

internal data class TabSelection(val marked:Int?, val inspecting:Boolean)

internal fun resolveTabSwitchSelection(targetTab:Int, currentMarked:Int?):TabSelection =
    if(targetTab==2 && currentMarked!=null) TabSelection(currentMarked,true)
    else TabSelection(null,false)

@Composable fun Detail(e:Exercise,nodes:Map<Int,Node>,sex:String,book:Notebook,initialCue:Int?,favorite:Boolean,
    toggleFavorite:()->Unit,switch:()->Unit,back:()->Unit,add:(()->Unit)?=null,noted:(String,String)->Unit,
    savedNote:String=book.note(e.fig),stats:ExercisePersonalStats?=null,
    savedCustom:Boolean=false,onToggleSaveCustom:(()->Unit)?=null) {
    val guides=remember(e){ e.guides }
    val faults=e.lesson.faults
    var issue by rememberSaveable(e.fig) { mutableStateOf(initialCue?.let { index->
        faults.indexOfFirst { it.label==guides.getOrNull(index)?.label }.coerceAtLeast(0)
    }) }
    var tab by rememberSaveable { mutableIntStateOf(if(initialCue==null)0 else 3) }
    var note by remember { mutableStateOf(savedNote) }
    LaunchedEffect(savedNote){ note=savedNote }
    var undoNote by rememberSaveable { mutableStateOf<String?>(null) }
    var flip by remember { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var peel by rememberSaveable { mutableStateOf(false) }
    var reveal by rememberSaveable { mutableStateOf(true) }
    var showForceLines by rememberSaveable { mutableStateOf(false) }
    var marked by rememberSaveable(sex){ mutableStateOf<Int?>(null) }
    var inspecting by rememberSaveable(sex){ mutableStateOf(false) }
    var reset by remember { mutableIntStateOf(0) }
    var progress by rememberSaveable { mutableFloatStateOf(0f) }
    val phase by remember { derivedStateOf { when {progress<.46f->"向心";progress>.54f->"离心";else->"顶峰"} } }
    val activation by remember { derivedStateOf {
        MuscleActivation.evaluate(progress,floatArrayOf(Paper.prime.red,Paper.prime.green,Paper.prime.blue),Paper.dark)
    } }
    var playing by rememberSaveable { mutableStateOf(false) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var motionMode by rememberSaveable { mutableStateOf(false) }
    var animated by remember { mutableStateOf(e.motion!=null) }
    var ready by remember(sex,motionMode){mutableStateOf(false)}
    var safety by rememberSaveable { mutableStateOf(false) }
    val fault=faults[issue ?: 0]
    val binding=remember(e,sex,tab,fault,nodes){
        val base=e.roles.getValue(sex)
        if(tab==3)fault.binding(base,nodes) else base
    }
    val display=remember(e,sex,binding){e.copy(roles=e.roles+(sex to binding))}
    val compare=tab==3 && binding.compensation.isNotEmpty()
    val preset=if(compare)binding.compare else binding.normal
    val biomechanics=remember(e,sex,nodes){ e.resolvedBiomechanics(nodes,sex) }
    fun save(value:String){ book.save(e.fig,value);note=value.trim();noted(e.fig,note) }
    fun clearSelection(){marked=null;inspecting=false}
    fun rest(){motionMode=false;playing=false;progress=0f;clearSelection();reset++}
    fun changeTab(next:Int){
        val resolved=resolveTabSwitchSelection(next,marked)
        if(motionMode && next!=1){
            motionMode=false;playing=false;progress=0f
        }
        tab=next
        marked=resolved.marked
        inspecting=resolved.inspecting
        issue=null
        reset++
        reveal=true
    }
    fun showIssue(i:Int){
        changeTab(3);issue=i;playing=false
    }
    fun inspect(id:Int){
        if(motionMode)rest()
        marked=id;inspecting=true;reset++
    }
    if(editing) NoteEditor(note.ifBlank {e.reminder},note.isNotBlank(),{editing=false}){undoNote=note;save(it);editing=false}
    LaunchedEffect(playing,speed,ready) {
        if(playing && ready) {
            var last=withFrameNanos { it }
            while(true) withFrameNanos {
                progress=(progress+(it-last)*speed/4_000_000_000f)%1f
                last=it
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height=maxHeight
        val total=with(LocalDensity.current){height.toPx()}
        val stops=listOf(.19f,.55f,1f-49.dp/height)
        var dock by rememberSaveable { mutableIntStateOf(1) }
        var drag by remember { mutableStateOf<Float?>(null) }
        val fraction by animateFloatAsState(drag ?: stops[dock],if(drag!=null) snap() else spring(.9f,420f),label="sheet")
        val top=height*fraction.coerceIn(stops.first(),stops.last())
        val dragHandle=rememberDraggableState { delta->
            drag=((drag ?: fraction)+delta/total).coerceIn(stops.first(),stops.last())
        }
        BackHandler(enabled=marked!=null || issue!=null || dock!=1){
            when { marked!=null->{clearSelection();reset++}
                dock!=1->dock=1
                else->changeTab(0) }
        }
        Column(Modifier.fillMaxWidth().height(top).graphPaper()) {
            Box(Modifier.fillMaxWidth().background(Paper.canvas).heightIn(min=52.dp).padding(horizontal=10.dp)) {
                BackButton(onClick=back,modifier=Modifier.align(Alignment.CenterStart))
                Text(e.en,style=Paper.caption.copy(fontSize=12.5.sp),color=Paper.muted,
                    maxLines=1,overflow=TextOverflow.Ellipsis,
                    textAlign=androidx.compose.ui.text.style.TextAlign.Center,
                    modifier=Modifier.align(Alignment.Center).padding(horizontal=88.dp))
                Row(Modifier.align(Alignment.CenterEnd),verticalAlignment=Alignment.CenterVertically){
                    if(motionMode && animated){
                        OutlineAction("回解剖",onClick=::rest)
                    }
                    if(onToggleSaveCustom!=null){
                        if(motionMode && animated)Spacer(Modifier.width(8.dp))
                        OutlineAction(
                            if(savedCustom)"已离线缓存" else "保存离线",
                            selected=savedCustom,
                            activeColor=Paper.positive,
                            onClick=onToggleSaveCustom
                        )
                    }
                    if(add!=null && !e.isCustomAi){
                        if(motionMode && animated)Spacer(Modifier.width(8.dp))
                        OutlineAction("加入今日",selected=true,onClick=add)
                    }
                }
            }
            Box(Modifier.weight(1f).clipToBounds()) {
                AnatomyStage(display,sex,nodes,marked,compare,peel,reset,flip,reveal,0f,playhead={progress},
                    enableClips=true,moving=motionMode,onReady={ready=it},
                    showForceLines=showForceLines,
                    onPick={ id->if(motionMode)playing=false;marked=if(id==marked)null else id;inspecting=false },
                    onAnimation={animated=it;if(!it)motionMode=false},overlay={
                        if(top>240.dp){
                            Legend(compare)
                            if(!animated)JointArc(binding.rom,progress,e.joint)
                            if(!motionMode){
                                Column(Modifier.align(Alignment.CenterEnd).padding(end=14.dp,top=16.dp),
                                    verticalArrangement=Arrangement.spacedBy(8.dp),horizontalAlignment=Alignment.End){
                                    Column(Modifier.width(52.dp).clip(Paper.corner)
                                        .background(Paper.elevated.copy(alpha=.92f))
                                        .border(1.dp,Paper.rule,Paper.corner)){
                                        RailTool(if(peel)"还原" else "剥离",peel,isToggle=true){peel=!peel}
                                        if(preset.fade.isNotEmpty()){
                                            Rule()
                                            RailTool(if(reveal)"透视" else "全层",reveal,isToggle=true){clearSelection();reveal=!reveal;peel=false}
                                        }
                                        Rule()
                                        RailTool("力线",showForceLines,isToggle=true,desc="显示肌肉起止点拉力线"){showForceLines=!showForceLines}
                                    }
                                    Column(Modifier.width(52.dp).clip(Paper.corner)
                                        .background(Paper.elevated.copy(alpha=.92f))
                                        .border(1.dp,Paper.rule,Paper.corner)){
                                        RailTool(if(sex=="Male")"♂ 男" else "♀ 女",false,
                                            desc=if(sex=="Male")"切换至女性模型" else "切换至男性模型"){clearSelection();switch()}
                                        Rule()
                                        RailTool("转面",false){clearSelection();flip++}
                                        Rule()
                                        RailTool("复位",false){rest();peel=false;reveal=true;showForceLines=false}
                                    }
                                }
                            }
                        }
                    },preview={
                        Box(Modifier.fillMaxSize().graphPaper(),contentAlignment=Alignment.Center){
                            Image(painterResource(e.plate()),null,Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
                        }
                    })
                val picked=marked?.let(nodes::get)
                if(picked!=null) {
                    val side=if(picked.x>0.2)"左" else if(picked.x<-.2)"右" else ""
                    val role=when(picked.id){
                        in binding.prime->"主动"
                        in binding.compensation->if(compare)"参与对照" else ""
                        in binding.synergist->"协同"
                        in binding.stabilizer->"稳定"
                        else->""
                    }
                    Row(Modifier.align(Alignment.BottomCenter).padding(horizontal=12.dp,vertical=6.dp)
                        .background(Paper.action,Paper.corner),verticalAlignment=Alignment.CenterVertically){
                        Text(listOf(role,side+picked.zh,"详解 ›").filter{it.isNotEmpty()}.joinToString(" · "),
                            Modifier.weight(1f,false).clickable {changeTab(2);inspect(picked.id);if(dock==2)dock=1}
                                .padding(horizontal=13.dp,vertical=11.dp),style=Paper.caption.copy(fontSize=13.sp),
                            color=Paper.onAction,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Box(Modifier.size(44.dp).clickable{clearSelection();reset++}.semantics {contentDescription="取消选中"},
                            contentAlignment=Alignment.Center){Text("×",style=Paper.title,color=Paper.onAction)}
                    }
                } else if(motionMode && animated && ready && top>240.dp){
                    Text("3D 动作示意  ·  "+phase,Modifier.align(Alignment.BottomStart).padding(8.dp)
                        .background(Paper.elevated.copy(alpha=.90f),Paper.corner)
                        .border(1.dp,Paper.rule,Paper.corner).padding(horizontal=8.dp,vertical=4.dp),
                        style=Paper.caption,color=Paper.ink)
                    val actCol=if(activation.phase==MusclePhase.ECCENTRIC) Paper.assist else Paper.prime
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            .clip(Paper.corner)
                            .background(Paper.elevated.copy(alpha=.92f))
                            .border(1.dp,Paper.rule,Paper.corner)
                            .padding(horizontal=9.dp,vertical=5.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(6.dp)
                    ){
                        Box(Modifier.size(6.dp).clip(CircleShape).background(actCol))
                        Text(
                            "${biomechanics.muscleLabel.substringBefore(" · ")} · ${activation.phase.label}",
                            style=Paper.caption.copy(fontSize=11.sp,fontWeight=FontWeight.SemiBold),
                            color=Paper.ink,
                            maxLines=1
                        )
                        Box(Modifier.width(28.dp).height(4.dp).clip(Paper.pill).background(Paper.inset)){
                            Box(Modifier.fillMaxWidth(activation.contraction.coerceIn(0.08f,1f)).fillMaxHeight().clip(Paper.pill).background(actCol))
                        }
                    }
                } else if(playing && !animated && guides.size>1 && top>240.dp){
                    val prompt=when(e.fig){
                        "FIG.001"->if(progress<.5f)"肘向下拉" else "控制还原"
                        "FIG.002"->if(progress<.5f)"双臂推起" else "控制下放"
                        else->if(progress<.5f)"伸髋站直" else "臀部后移"
                    }
                    Text(prompt,Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                        .background(Paper.elevated,Paper.corner).border(1.dp,Paper.rule,Paper.corner)
                        .padding(horizontal=10.dp,vertical=5.dp),style=Paper.caption.copy(fontSize=13.sp),color=Paper.ink)
                }
            }
            if(top>240.dp) {
                Player({progress},playing,animated,speed,this@BoxWithConstraints.maxWidth>=380.dp,
                    toggle={
                        if(!playing){clearSelection();motionMode=animated}
                        playing=!playing
                    },seek={playing=false;clearSelection();motionMode=animated;progress=it},
                    rate={speed=if(speed==2f).25f else speed*2})
            }
        }
        val drawerShape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp)
        Column(
            Modifier.fillMaxWidth().height(height-top)
                .shadow(if(Paper.dark) 0.dp else 14.dp,drawerShape,ambientColor=Paper.shadow,spotColor=Paper.shadow)
                .clip(drawerShape)
                .align(Alignment.BottomCenter)
                .background(Paper.elevated)
        ) {
            Column(Modifier.fillMaxWidth().draggable(dragHandle,Orientation.Vertical,onDragStopped={ velocity->
                val projected=(drag ?: fraction)+velocity*.12f/total
                dock=stops.indices.minBy{abs(stops[it]-projected)}
                drag=null
            })) {
                if(dock==2 && drag==null) {
                    Column(Modifier.fillMaxWidth().height(49.dp).clickable {dock=1}
                        .semantics{contentDescription="打开动作手稿"},
                        horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.Center){
                        Grip()
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(e.zh,style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink,
                                maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("⌃",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().padding(top=8.dp,bottom=2.dp),contentAlignment=Alignment.Center){Grip()}
                    Row(Modifier.fillMaxWidth().padding(start=Paper.gutter,end=14.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable{dock=if(dock==1)0 else 1}.semantics {
                            stateDescription=if(dock==1)"半屏阅读" else "展开阅读"
                            customActions=listOf(CustomAccessibilityAction("全屏观察模型"){dock=2;true})
                        }.padding(vertical=4.dp)) {
                            Text(e.zh,style=Paper.title.copy(fontSize=22.sp),maxLines=1,overflow=TextOverflow.Ellipsis)
                            Row(Modifier.padding(top=2.dp),verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(6.dp).background(Paper.prime))
                                Spacer(Modifier.width(6.dp))
                                Text(nodes.summary(binding.prime),style=Paper.caption.copy(fontSize=13.sp),
                                    color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                        }
                        Box(Modifier.size(48.dp).clickable(onClick=toggleFavorite)
                            .semantics{contentDescription=if(favorite)"已收藏" else "收藏"},
                            contentAlignment=Alignment.Center){
                            Text(if(favorite)"★" else "☆",style=Paper.title.copy(fontSize=19.sp),
                                color=if(favorite)Paper.brass else Paper.muted)
                        }
                        val open=LocalCoach.current
                        AiBadge("感觉不对？AI 调"){open(e.motionFig)}
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                listOf("动作要点","力学原理","参与肌肉","常见错误").forEachIndexed { i,t->
                    val selectedTab=tab==i
                    Column(Modifier.weight(1f).semantics {selected=selectedTab}.clickable {
                        changeTab(i)
                    },horizontalAlignment=Alignment.CenterHorizontally){
                        Box(Modifier.heightIn(min=46.dp),contentAlignment=Alignment.Center) {
                            Text(t,style=Paper.label.copy(fontSize=13.5.sp,fontWeight=if(selectedTab)FontWeight.SemiBold else FontWeight.Normal),
                                color=if(selectedTab)Paper.ink else Paper.muted,maxLines=1)
                        }
                        Box(Modifier.height(if(selectedTab)2.dp else 1.dp).fillMaxWidth()
                            .background(if(selectedTab)Paper.ink else Paper.rule))
                    }
                }
            }
            val stepsScroll=rememberScrollState()
            val mechScroll=rememberScrollState()
            val musclesScroll=rememberScrollState()
            val errorScroll=rememberScrollState()
            LaunchedEffect(issue){errorScroll.scrollTo(0)}
            LaunchedEffect(marked,inspecting,tab){
                if(tab==2 && inspecting)musclesScroll.scrollTo(0)
            }
            val scroll=when(tab){0->stepsScroll;1->mechScroll;2->musclesScroll;else->errorScroll}
            Box(Modifier.weight(1f).fillMaxWidth()){
            Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(horizontal=Paper.gutter)) {
                when(tab) {
                    0->{
                        val activeStep by remember(e.lesson.steps.size){
                            derivedStateOf {
                                if(motionMode || playing || progress>0f) LessonPhaseSync.stepForProgress(progress,e.lesson.steps.size)
                                else -1
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if(stats!=null){
                            val rm=if(stats.best1RmKg>0.0) " · 估 1RM "+String.format(java.util.Locale.US,"%.1f",stats.best1RmKg)+" kg" else ""
                            Row(
                                Modifier.fillMaxWidth().padding(bottom=10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Paper.tint)
                                    .padding(horizontal=12.dp,vertical=9.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.positive))
                                Spacer(Modifier.width(8.dp))
                                Text("上次 ${stats.lastBestLabel}$rm · ${stats.sessions} 次",
                                    style=Paper.number.copy(fontSize=12.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive)
                            }
                        }
                        if(note.isNotBlank()){
                            Row(
                                Modifier.fillMaxWidth().padding(bottom=10.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Paper.canvas)
                                    .padding(start=12.dp,end=8.dp,top=6.dp,bottom=6.dp),
                                verticalAlignment=Alignment.CenterVertically
                            ){
                                Box(Modifier.width(3.dp).height(24.dp).clip(Paper.pill).background(Paper.brass))
                                Spacer(Modifier.width(10.dp))
                                Text(note,style=Paper.subtitle.copy(fontSize=14.5.sp),color=Paper.ink,modifier=Modifier.weight(1f))
                                QuietAction("编辑",align=Alignment.CenterEnd,modifier=Modifier.padding(horizontal=6.dp)){editing=true}
                            }
                        } else if(!undoNote.isNullOrBlank()){
                            QuietAction("撤销删除个人口令",color=Paper.ink){save(undoNote.orEmpty());undoNote=null}
                        }
                        LessonNotes(
                            e=e,
                            activeStep=activeStep,
                            openFault=::showIssue,
                            seek={time->
                                clearSelection()
                                if(animated) motionMode=true
                                progress=time
                                playing=false
                                dock=1
                            },
                            focusMuscle={
                                changeTab(2);inspect(binding.prime.first());dock=1
                            }
                        )
                        if(note.isBlank()){
                            Spacer(Modifier.height(4.dp))
                            QuietAction("＋ 记一条个人口令",color=Paper.ink){editing=true}
                        }
                    }
                    1->BiomechanicsView(
                        e=e,
                        spec=biomechanics,
                        progress=progress,
                        onScrub={ p ->
                            playing=false
                            clearSelection()
                            if(animated) motionMode=true
                            progress=p
                        },
                        onOpenMuscles={
                            changeTab(2)
                            inspect(binding.prime.first())
                            dock=1
                        }
                    )
                    2->MuscleList(nodes,binding,marked,inspecting){ id->
                        inspect(id)
                    }
                    else->{
                        val coach=LocalCoach.current
                        IssueOptions(faults,issue ?: 0,::showIssue){safety=true;playing=false}
                        Rule()
                        FaultExplanation(fault)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            when {
                                note!=fault.cue->OutlineAction(if(note.isBlank())"记住这条" else "替换口令",true){
                                    undoNote=note
                                    save(fault.cue)
                                }
                                undoNote!=null->OutlineAction("已记住 · 撤销",true){save(undoNote.orEmpty());undoNote=null}
                                else->OutlineAction("已记住 · 编辑",true){editing=true}
                            }
                            QuietAction("带入纠偏 ›"){coach(e.fig+":step:"+(issue ?: 0))}
                        }
                        if(compare){
                            Spacer(Modifier.height(6.dp))
                            Rule()
                            Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                listOf("参与对照" to binding.compensation,"目标肌" to binding.prime).forEachIndexed { i,(label,ids)->
                                    if(i==1)VerticalRule(34.dp)
                                    Column(Modifier.weight(1f).clickable{inspect(ids.first())}
                                        .padding(start=if(i==1)14.dp else 0.dp,end=if(i==0)10.dp else 0.dp,top=8.dp,bottom=8.dp)) {
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Box(Modifier.size(6.dp).background(if(i==0)Paper.warning else Paper.positive))
                                            Spacer(Modifier.width(6.dp))
                                            Text("$label ›",style=Paper.caption.copy(fontSize=13.sp),
                                                color=if(i==0)Paper.warning else Paper.positive)
                                        }
                                        Text(nodes.summary(ids),style=Paper.label,modifier=Modifier.padding(top=4.dp))
                                    }
                                }
                            }
                        }
                        Rule()
                        BookRows(e,fault)
                    }
                }
                Spacer(Modifier.height(76.dp))
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent,Paper.elevated))))
            }
        }
        if(safety) {
            BackHandler{safety=false}
            Column(Modifier.fillMaxSize().background(Paper.canvas).padding(Paper.gutter).verticalScroll(rememberScrollState())) {
                SafetyNotice()
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                    OutlineAction("关闭提示"){safety=false}
                    QuietAction("返回"){back()}
                }
            }
        }
    }
}

@Composable private fun RailTool(text:String, active:Boolean, isToggle:Boolean=false, desc:String?=null, onClick:()->Unit){
    Column(Modifier.fillMaxWidth().heightIn(min=42.dp)
        .background(if(active && !isToggle) Paper.action else if(active) Paper.tint else Color.Transparent)
        .clickable(onClick=onClick)
        .let { if(desc!=null) it.semantics { contentDescription=desc } else it }
        .padding(horizontal=4.dp,vertical=6.dp),
        horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.Center){
        if(isToggle){
            Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(if(active) Paper.positive else Color.Transparent)
                .border(1.dp,if(active) Paper.positive else Paper.muted,androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.height(3.dp))
        }
        Text(text,style=Paper.caption.copy(fontSize=11.sp,lineHeight=13.sp,
            fontWeight=if(active)FontWeight.SemiBold else FontWeight.Normal),
            color=if(active && !isToggle) Paper.onAction else if(active) Paper.positive else Paper.ink,
            maxLines=1)
    }
}

@Composable private fun Player(
    playhead:()->Float,playing:Boolean,animated:Boolean,speed:Float,wide:Boolean,
    toggle:()->Unit,seek:(Float)->Unit,rate:()->Unit
){
    val phase by remember(playhead){derivedStateOf {
        val progress=playhead()
        when {progress<.46f->0;progress>.54f->2;else->1}
    }}
    Column(Modifier.fillMaxWidth().background(Paper.canvas)){
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.heightIn(min=48.dp).clickable(onClick=toggle),contentAlignment=Alignment.Center){
            Row(Modifier.height(36.dp)
                .then(
                    if(!playing && !Paper.dark) Modifier.shadow(
                        elevation=4.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    ) else Modifier
                )
                .clip(Paper.pill)
                .background(if(playing)Paper.action else Paper.elevated)
                .padding(horizontal=13.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Canvas(Modifier.size(7.dp)){
                    val c=if(playing)Paper.onAction else Paper.ink
                    if(playing){
                        drawRect(c,Offset(0f,0f),Size(size.width*.34f,size.height))
                        drawRect(c,Offset(size.width*.66f,0f),Size(size.width*.34f,size.height))
                    } else {
                        drawPath(Path().apply{moveTo(0f,0f);lineTo(size.width,size.height*.5f);lineTo(0f,size.height);close()},color=c)
                    }
                }
                Text(when{playing->"暂停"; animated->"播放动作";else->"关节示意"},
                    style=Paper.actionLabel.copy(fontSize=12.sp,fontWeight=if(playing)FontWeight.SemiBold else FontWeight.Normal),
                    color=if(playing)Paper.onAction else Paper.ink,maxLines=1)
            }
        }
        Column(Modifier.weight(1f)) {
            Timeline(playhead,seek)
            Row(Modifier.fillMaxWidth().padding(horizontal=2.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                val labels=if(wide && LocalDensity.current.fontScale<=1.1f)
                    listOf("向心 CONC","顶峰","离心 ECC") else listOf("向心","顶峰","离心")
                labels.forEachIndexed {i,t->
                    Text(t,style=Paper.micro.copy(fontSize=10.sp,lineHeight=12.sp,
                        fontWeight=if(phase==i)FontWeight.SemiBold else FontWeight.Normal),
                        color=if(phase==i) Paper.ink else Paper.muted)
                }
            }
        }
        OutlineAction(when(speed){1f->"1×";2f->"2×";else->"$speed×"},
            modifier=Modifier.semantics{stateDescription="播放速度 $speed 倍"}){rate()}
    }
    Spacer(Modifier.height(8.dp))
    }
}

@Composable private fun Grip(){
    Box(Modifier.width(38.dp).height(4.dp).clip(CircleShape).background(Paper.strong))
}

@Composable private fun BoxScope.Legend(compare:Boolean) {
    val keys=if(compare)listOf("目标" to Paper.positive,"对照" to Paper.warning)
        else listOf("主动" to Paper.prime,"协同" to Paper.assist,"稳定" to Paper.steady)
    Column(Modifier.align(Alignment.TopStart).padding(8.dp)
        .background(Paper.canvas.copy(alpha=.74f),Paper.corner)
        .padding(horizontal=7.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
        keys.forEach { (title,color)->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(color))
                Text(title,Modifier.padding(start=5.dp),style=Paper.caption.copy(fontSize=11.sp,lineHeight=15.sp),color=Paper.ink)
            }
        }
    }
}

@Composable private fun Timeline(playhead:()->Float,seek:(Float)->Unit) {
    val scrub by rememberUpdatedState(seek)
    // Read the continuous playhead only during drawing. A transparent Material
    // slider underneath the scale used to recompose and measure every frame.
    Box(Modifier.fillMaxWidth().height(40.dp)
        .semantics {
            contentDescription="动作进度"
            progressBarRangeInfo=ProgressBarRangeInfo(playhead(),0f..1f)
            setProgress { scrub(it.coerceIn(0f,1f));true }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down=awaitFirstDown()
                val inset=4.dp.toPx()
                fun fraction(x:Float)=((x-inset)/(size.width-2*inset).coerceAtLeast(1f)).coerceIn(0f,1f)
                down.consume()
                scrub(fraction(down.position.x))
                drag(down.id){change->
                    change.consume()
                    scrub(fraction(change.position.x))
                }
            }
        },contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(20.dp).padding(horizontal=4.dp)) {
            val progress=playhead()
            val y=center.y
            drawLine(Paper.strong,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
            drawLine(Paper.action,Offset(0f,y),Offset(size.width*progress,y),2.dp.toPx())
            for(i in 0..20) {
                val x=i*size.width/20
                val len=(if(i%10==0) 5 else 2).dp.toPx()
                drawLine(Paper.muted,Offset(x,y-len),Offset(x,y+len),1.dp.toPx())
            }
            drawCircle(Paper.action,4.5.dp.toPx(),Offset(size.width*progress,y))
        }
    }
}

@Composable private fun BoxScope.JointArc(angles:List<Int>,progress:Float,joint:String) {
    val phase=1-abs(2*progress-1)
    val scaled=phase*(angles.size-1)
    val i=scaled.toInt().coerceAtMost(angles.size-2)
    val value=angles[i]+(angles[i+1]-angles[i])*(scaled-i)
    val start=when {joint.startsWith("肩")->90f;joint.startsWith("髋")->120f;else->180f}
    val delta=(angles.last()-angles.first()).toFloat()
    var showAngle by rememberSaveable {mutableStateOf(true)}
    Column(Modifier.align(Alignment.TopEnd).padding(end=8.dp,top=8.dp)
        .background(Paper.canvas.copy(alpha=.86f),Paper.corner)
        .border(1.dp,Paper.rule,Paper.corner)
        .clickable{showAngle=!showAngle}
        .padding(horizontal=8.dp,vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.size(48.dp)) {
            val radius=size.width*.41f
            val arc=Size(radius*2,radius*2)
            val origin=center-Offset(radius,radius)
            val offset=value-angles.first()
            val sweep=if(angles.size>2) offset else delta*phase
            fun end(deg:Float)=center+Offset(cos(deg*PI/180).toFloat(),sin(deg*PI/180).toFloat())*radius
            drawArc(Paper.strong,start,delta,false,origin,arc,style=Stroke(1.dp.toPx()))
            drawArc(Paper.action,start,sweep,false,origin,arc,style=Stroke(2.dp.toPx()))
            drawLine(Paper.muted,center,end(start),1.dp.toPx())
            drawLine(Paper.action,center,end(start+sweep),1.7.dp.toPx())
            drawCircle(Paper.action,3.dp.toPx(),end(start+sweep))
            drawCircle(Paper.ink,2.dp.toPx())
        }
        Text(joint,style=Paper.caption)
        Text(if(showAngle)"${value.roundToInt()}°" else "参考角度",style=Paper.number.copy(fontSize=11.sp),color=Paper.action)
    }
}
