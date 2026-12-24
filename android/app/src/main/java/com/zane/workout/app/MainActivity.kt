package com.zane.workout.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import com.zane.workout.featureatlas.*
import com.zane.workout.featurecoach.*
import com.zane.workout.featuresettings.Profile
import com.zane.workout.featureworkout.Today
import kotlinx.coroutines.*

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        // Set theme synchronously before first frame to prevent cold-boot Light flash in Nocturne mode
        Paper.useDark(Notebook(applicationContext).theme=="nocturne")
        enableEdgeToEdge()
        setContent {
            VesaliusTheme {
                val view=LocalView.current
                val isDark=Paper.dark
                SideEffect {
                    val window=(view.context as? android.app.Activity)?.window ?: return@SideEffect
                    window.statusBarColor=Paper.canvas.toArgb()
                    window.navigationBarColor=Paper.elevated.toArgb()
                    val ctrl=WindowCompat.getInsetsController(window,view)
                    ctrl.isAppearanceLightStatusBars=!isDark
                    ctrl.isAppearanceLightNavigationBars=!isDark
                }
                Box(Modifier.fillMaxSize().background(Paper.canvas).safeDrawingPadding(),contentAlignment=Alignment.Center) {
                    var retry by remember{mutableIntStateOf(0)}
                    val data by produceState<Result<Training>?>(null,retry) {
                        withContext(AndroidUiDispatcher.Main){
                            value=withContext(Dispatchers.IO){runCatching{Training.open(applicationContext)}}
                        }
                    }
                    val t=data?.getOrNull()
                    if(t!=null){
                        LaunchedEffect(t){ Paper.useDark(t.book.theme=="nocturne") }
                        DisposableEffect(t){
                            val observer=LifecycleEventObserver{_,event->
                                if(event==Lifecycle.Event.ON_RESUME){
                                    val now=java.time.LocalDate.now().toString()
                                    if(t.diary.value.date==now || java.time.LocalTime.now().hour !in 0..4) t.refreshDate(now)
                                }
                            }
                            lifecycle.addObserver(observer)
                            onDispose{lifecycle.removeObserver(observer)}
                        }
                        var routes by rememberSaveable { mutableStateOf(listOf<String>()) }
                        val saved=rememberSaveableStateHolder()
                        val push:(String)->Unit = { next ->
                            if(next.isNotEmpty() && routes.lastOrNull()!=next) routes = routes + next
                        }
                        val pop:()->Unit = {
                            if(routes.isNotEmpty()) routes = routes.dropLast(1)
                        }
                        val currentRoute = routes.lastOrNull().orEmpty()
                        BackHandler(enabled=routes.isNotEmpty(),onBack=pop)
                        CompositionLocalProvider(
                            LocalCoach provides push,
                            LocalPlate provides ::exercisePlateRes
                        ){
                            when{
                                currentRoute.isEmpty() -> saved.SaveableStateProvider("home"){ Home(t) }
                                currentRoute=="settings" -> CoachSettings(pop)
                                currentRoute=="ask" -> BookAsk(localDigest={t.diary.value.localDigest28d(t.exercises)},back=pop)
                                currentRoute.startsWith("ask:") -> BookAsk(exerciseName=currentRoute.removePrefix("ask:"),localDigest={t.diary.value.localDigest28d(t.exercises)},back=pop)
                                else -> Coach(t,t.exercises.getValue(currentRoute.substringBefore(':')),pop,
                                    Observation.entries.find{it.name==currentRoute.substringAfter(':',"")},
                                    currentRoute.substringAfter(":step:","").toIntOrNull())
                            }
                        }
                    }else if(data?.isFailure==true){
                        android.util.Log.e("Training","Open failed",data?.exceptionOrNull())
                        Stamp("未能打开训练记录 · 重试",true){retry++}
                    }else Text("Zane",style=Paper.title.copy(fontFamily=Paper.latin))
                }
            }
        }
    }
}

@Composable private fun Home(t:Training){
    val ctx=LocalContext.current
    val haptic=LocalHapticFeedback.current
    val density=LocalDensity.current
    val diary by t.diary.collectAsState()
    var tab by rememberSaveable{mutableIntStateOf(0)}
    var profileResetKey by rememberSaveable{mutableIntStateOf(0)}
    var detail by rememberSaveable{mutableStateOf("")}
    var issue by rememberSaveable{mutableStateOf(false)}
    var atlasFull by rememberSaveable{mutableStateOf(false)}
    var restStartedAtMs by rememberSaveable(diary.date){mutableLongStateOf(0L)}
    var restTargetSec by rememberSaveable{mutableIntStateOf(90)}
    var restElapsed by remember{mutableIntStateOf(0)}
    var restAlerted by remember{mutableStateOf(false)}
    val holder=rememberSaveableStateHolder()
    val e=t.exercises[detail]
    var added by rememberSaveable{mutableStateOf("")}
    var lastWallDate by rememberSaveable{mutableStateOf(java.time.LocalDate.now().toString())}
    LaunchedEffect(t){
        withContext(AndroidUiDispatcher.Main){
            while(isActive){
                val now=java.time.LocalDate.now().toString()
                if(now!=lastWallDate){
                    lastWallDate=now
                    t.refreshDate(now)
                }
                delay(30000)
            }
        }
    }
    LaunchedEffect(added){if(added.isNotBlank()){delay(2600);added=""}}
    LaunchedEffect(restStartedAtMs,restTargetSec){
        if(restStartedAtMs<=0L){restElapsed=0;restAlerted=false;return@LaunchedEffect}
        restAlerted=false
        while(true){
            val elapsed=((System.currentTimeMillis()-restStartedAtMs)/1000L).toInt().coerceAtLeast(0)
            restElapsed=elapsed
            if(!restAlerted && elapsed>=restTargetSec){
                restAlerted=true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            delay(1000L)
        }
    }
    val startRest={restStartedAtMs=System.currentTimeMillis();restElapsed=0;restAlerted=false}
    val clearRest={restStartedAtMs=0L;restElapsed=0;restAlerted=false}
    val cycleRestTarget={
        val presets=listOf(60,90,120,180)
        restTargetSec=presets[(presets.indexOf(restTargetSec)+1)%presets.size]
        restAlerted=restElapsed>=restTargetSec
    }
    val imeVisible=WindowInsets.ime.getBottom(density)>0
    val hasApiKey=Config.read(ctx).key.isNotBlank()

    if(e!=null){
        BackHandler{detail=""}
        var sex by remember{mutableStateOf(t.book.sex)}
        var fav by remember{mutableStateOf(t.book.favorites)}
        Column(Modifier.fillMaxSize()){
            if(restStartedAtMs>0L){
                StickyRestBar(
                    elapsed=restElapsed,
                    targetSec=restTargetSec,
                    onCycleTarget=cycleRestTarget,
                    onReset=startRest,
                    onClose=clearRest,
                    onReturnToday={detail="";tab=0}
                )
            }
            Box(Modifier.weight(1f)){
                Detail(
                    e=e,
                    nodes=t.catalog.nodes.getValue(sex),
                    sex=sex,
                    book=t.book,
                    initialCue=if(issue)e.guides.indexOfFirst{it.compare} else null,
                    favorite=e.fig in fav,
                    toggleFavorite={fav=if(e.fig in fav)fav-e.fig else fav+e.fig;t.book.favorites=fav},
                    switch={sex=if(sex=="Male")"Female" else "Male";t.book.sex=sex},
                    back={detail=""},
                    noted=t::note,
                    savedNote=diary.notes[e.fig] ?: t.book.note(e.fig),
                    stats=diary.exerciseStats(e.fig)
                )
            }
        }
        return
    }
    BackHandler(enabled=tab!=0){tab=0;atlasFull=false}
    Column(Modifier.fillMaxSize()){
        if(diary.failed)Text("本地写入失败，请导出记录并检查存储空间",style=Paper.label,color=Paper.warning)
        if(restStartedAtMs>0L){
            StickyRestBar(
                elapsed=restElapsed,
                targetSec=restTargetSec,
                onCycleTarget=cycleRestTarget,
                onReset=startRest,
                onClose=clearRest,
                onReturnToday=if(tab!=0) ({tab=0}) else null
            )
        }
        Box(Modifier.weight(1f)){
            holder.SaveableStateProvider(tab){
                when(tab){
                    0->Today(
                        t=t,
                        d=diary,
                        onRestStart=startRest,
                        onRestClear=clearRest,
                        open={fig,err->t.book.visit(fig);issue=err;detail=fig}
                    )
                    1->Atlas(
                        catalog=t.catalog,
                        book=t.book,
                        notes=diary.notes,
                        add={ex->
                            val day=t.diary.value.today
                            t.edit(day.copy(lifts=day.lifts+Lift(ex.fig)))
                            added=ex.zh+" 已加入今日 · 查看 ›"
                        },
                        noted=t::note,
                        fullscreen={atlasFull=it},
                        statsOf={fig->diary.exerciseStats(fig)}
                    )
                    2->Profile(
                        t=t,
                        d=diary,
                        onSync={
                            try {
                                val res=Config.read(ctx).syncWorkouts(t)
                                "已同步 · 上传 ${res.uploaded} 项 · 云端共 ${res.total} 天"
                            } catch(_:SecurityException){ "请先在「AI 与云端服务」填写正确的服务令牌" }
                            catch(_:Exception){ "未能连接云端服务，本地记录已保留" }
                        },
                        onOpenExercise={fig->t.book.visit(fig);issue=false;detail=fig},
                        onGoToday={tab=0},
                        hasApiKey=hasApiKey,
                        resetKey=profileResetKey
                    )
                }
            }
            if(added.isNotEmpty())Text(added,modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=12.dp)
                .background(Paper.action,Paper.corner).clickable{added="";tab=0}
                .padding(horizontal=16.dp,vertical=12.dp),color=Paper.onAction,style=Paper.actionLabel)
        }
        if(!imeVisible && (tab!=1 || !atlasFull)){
            Rule(true)
            Row(Modifier.fillMaxWidth().background(Paper.elevated)){
                listOf("今日训练","动作解剖库","我的").forEachIndexed { i,title->
                    val active=i==tab
                    val color=if(active)Paper.ink else Paper.muted
                    Column(Modifier.weight(1f).semantics{selected=active;role=Role.Tab}.clickable{
                        if(i==2 && tab==2) profileResetKey++
                        tab=i
                    }.heightIn(min=58.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Box(Modifier.width(24.dp).height(2.dp).background(if(active)Paper.ink else Color.Transparent))
                        Spacer(Modifier.height(8.dp))
                        Canvas(Modifier.size(20.dp)){
                            fun p(x:Float,y:Float)=Offset(size.width*x,size.height*y)
                            val stroke=androidx.compose.ui.graphics.drawscope.Stroke(if(active)1.8.dp.toPx() else 1.5.dp.toPx())
                            fun line(a:Offset,b:Offset)=drawLine(color,a,b,stroke.width,StrokeCap.Round)
                            when(i){
                                0->for(y in listOf(.2f,.5f,.8f)){
                                    line(p(.08f,y),p(.15f,y+.07f));line(p(.15f,y+.07f),p(.25f,y-.06f));line(p(.4f,y),p(.91f,y))
                                }
                                1->{
                                    for(x in listOf(.08f,.5f,.92f))line(p(x,.18f),p(x,.9f))
                                    for(y in listOf(.13f,.84f))for(x in listOf(.08f,.92f))line(p(x,y),p(.5f,y+.08f))
                                }
                                else->{drawCircle(color,size.width*.18f,p(.5f,.27f),style=stroke)
                                    drawArc(color,180f,180f,false,p(.13f,.57f),size.copy(width=size.width*.74f,height=size.height*.68f),style=stroke)}
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(title,style=Paper.caption.copy(fontWeight=if(active)FontWeight.SemiBold else FontWeight.Normal),color=color)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable private fun StickyRestBar(
    elapsed:Int,
    targetSec:Int,
    onCycleTarget:()->Unit,
    onReset:()->Unit,
    onClose:()->Unit,
    onReturnToday:(()->Unit)?
){
    val pulse=rememberInfiniteTransition(label="rest_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue=0.4f,targetValue=1f,
        animationSpec=infiniteRepeatable(tween(900),RepeatMode.Reverse),
        label="rest_dot"
    )
    val reached=elapsed>=targetSec
    val remaining=(targetSec-elapsed).coerceAtLeast(0)
    val displaySec=if(reached)elapsed-targetSec else remaining
    val mins=(displaySec/60).toString().padStart(2,'0')
    val secs=(displaySec%60).toString().padStart(2,'0')
    val ratio=(elapsed.toFloat()/targetSec.coerceAtLeast(1)).coerceIn(0f,1f)
    val barColor=if(reached)Paper.brass else Paper.positive

    Column(Modifier.fillMaxWidth().background(Paper.elevated)){
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(start=Paper.gutter,end=4.dp),
            verticalAlignment=Alignment.CenterVertically){
            Row(Modifier.weight(1f).heightIn(min=48.dp)
                .clickable(onClick=onCycleTarget),
                verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(barColor.copy(alpha=if(reached)1f else dotAlpha)))
                Spacer(Modifier.width(8.dp))
                Text(
                    if(reached)"已到 ${targetSec}s · +$mins:$secs" else "休息 $mins:$secs",
                    style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                    color=if(reached)Paper.brass else Paper.ink
                )
                Spacer(Modifier.width(6.dp))
                Text("/ ${targetSec}s",style=Paper.micro,color=Paper.tick)
            }
            if(onReturnToday!=null){
                Box(Modifier.heightIn(min=48.dp).clickable(onClick=onReturnToday).padding(horizontal=10.dp),
                    contentAlignment=Alignment.Center){
                    Text("回训练",style=Paper.caption,color=Paper.positive)
                }
            }
            Box(Modifier.heightIn(min=48.dp).clickable(onClick=onReset).padding(horizontal=10.dp),
                contentAlignment=Alignment.Center){
                Text("重置",style=Paper.caption,color=Paper.muted)
            }
            Box(Modifier.size(48.dp).clickable(onClick=onClose)
                .semantics{contentDescription="关闭计时"},contentAlignment=Alignment.Center){
                Text("×",style=Paper.label,color=Paper.muted)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(3.dp)){
            drawRect(Paper.rule)
            drawRect(barColor,size=size.copy(width=size.width*ratio))
            for(mark in listOf(0.25f,0.5f,0.75f)){
                val x=size.width*mark
                drawLine(Paper.elevated,Offset(x,0f),Offset(x,size.height),1.dp.toPx())
            }
        }
        Rule()
    }
}
