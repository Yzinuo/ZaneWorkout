package com.zane.workout.app

import android.os.Bundle
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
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
    companion object {
        private var coldSplashPlayed = false
    }

    private var openLift by mutableStateOf<String?>(null)

    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent)
        if(intent.action==RestAlerts.OPEN)openLift=intent.getStringExtra("lift")
    }

    override fun onStart(){
        super.onStart()
        RestAlerts.foreground=true
    }

    override fun onStop(){
        RestAlerts.foreground=false
        super.onStop()
    }

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null && intent.action==RestAlerts.OPEN)openLift=intent.getStringExtra("lift")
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
                    window.navigationBarColor=Paper.canvas.toArgb()
                    val ctrl=WindowCompat.getInsetsController(window,view)
                    ctrl.isAppearanceLightStatusBars=!isDark
                    ctrl.isAppearanceLightNavigationBars=!isDark
                }
                val launchSplash = rememberSaveable {
                    val shouldShow = !coldSplashPlayed && intent.action != RestAlerts.OPEN
                    coldSplashPlayed = true
                    shouldShow
                }
                var showSplash by rememberSaveable { mutableStateOf(launchSplash) }
                var retry by remember{mutableIntStateOf(0)}
                val data by produceState<Result<Training>?>(null,retry) {
                    withContext(AndroidUiDispatcher.Main){
                        value=withContext(Dispatchers.IO){runCatching{Training.open(applicationContext)}}
                    }
                }
                val t=data?.getOrNull()
                Box(Modifier.fillMaxSize().background(Paper.canvas)) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding(),contentAlignment=Alignment.Center) {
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
                            LaunchedEffect(openLift){if(openLift!=null)routes=emptyList()}
                            val currentRoute = routes.lastOrNull().orEmpty()
                            BackHandler(enabled=routes.isNotEmpty(),onBack=pop)
                            CompositionLocalProvider(
                                LocalCoach provides push,
                                LocalPlate provides ::exercisePlateRes
                            ){
                                when{
                                    currentRoute.isEmpty() -> saved.SaveableStateProvider("home"){ Home(t,openLift){openLift=null} }
                                    currentRoute=="settings" -> CoachSettings(pop)
                                    currentRoute=="plan" -> PlanGenerator(t,initialPlanId=null,onApplied=pop,back=pop)
                                    currentRoute.startsWith("plan:") -> PlanGenerator(t,initialPlanId=currentRoute.removePrefix("plan:"),onApplied=pop,back=pop)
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
                        }else if(!showSplash){
                            ZaneDumbbellGlyph(Modifier.size(width = 36.dp, height = 40.dp))
                        }
                    }
                    if(showSplash){
                        ZaneSplashOverlay(
                            ready = t != null || data?.isFailure == true,
                            onFinished = { showSplash = false }
                        )
                    }
                }
            }
        }
    }
}

@Composable private fun Home(t:Training,openLift:String?,onOpened:()->Unit){
    val ctx=LocalContext.current
    val haptic=LocalHapticFeedback.current
    val density=LocalDensity.current
    val diary by t.diary.collectAsState()
    var tab by rememberSaveable{mutableIntStateOf(0)}
    var profileResetKey by rememberSaveable{mutableIntStateOf(0)}
    var detail by rememberSaveable{mutableStateOf("")}
    var issue by rememberSaveable{mutableStateOf(false)}
    var atlasFull by rememberSaveable{mutableStateOf(false)}
    var inlineRestVisible by rememberSaveable{mutableStateOf(false)}
    var rest by remember{mutableStateOf(RestAlerts.restore(ctx))}
    var restTargetSec by rememberSaveable{mutableIntStateOf(rest?.seconds ?: 90)}
    var restElapsed by remember{mutableIntStateOf(0)}
    var alertsEnabled by remember{mutableStateOf(RestAlerts.enabled(ctx))}
    fun clearRest(){
        RestAlerts.cancel(ctx)
        rest=null
        restElapsed=0
    }
    fun schedule(timer:Rest){
        rest=timer
        restElapsed=((SystemClock.elapsedRealtime()-timer.start)/1000).toInt().coerceAtLeast(0)
        RestAlerts.schedule(ctx,timer)
    }
    fun startRest(id:String){
        val current=t.diary.value
        val lift=current.today.lifts.find{it.id==id} ?: return
        current.restFor(id,t.exercises.getValue(lift.fig).zh,restTargetSec)?.let(::schedule)
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        alertsEnabled=RestAlerts.enabled(ctx)
        if(alertsEnabled)rest?.takeIf{it.due>SystemClock.elapsedRealtime()}?.let(::schedule)
    }
    val lifecycle=(ctx as ComponentActivity).lifecycle
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME){
                val enabled=RestAlerts.enabled(ctx)
                if(enabled && !alertsEnabled)rest?.takeIf{it.due>SystemClock.elapsedRealtime()}?.let(::schedule)
                alertsEnabled=enabled
            }
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(openLift){
        if(openLift!=null){
            detail=""
            tab=0
            atlasFull=false
        }
    }
    LaunchedEffect(diary.today,rest){
        val active=rest ?: return@LaunchedEffect
        val lift=diary.today.lifts.find{it.id==active.liftId}
        if(diary.date!=active.date || diary.today.finished || lift==null){
            clearRest()
        } else if(active.due>SystemClock.elapsedRealtime()){
            val updated=diary.restFor(lift.id,t.exercises.getValue(lift.fig).zh,active.seconds)
            if(updated!=null && updated.line!=active.line)schedule(updated.copy(start=active.start))
        }
    }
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
    LaunchedEffect(rest){
        val timer=rest ?: return@LaunchedEffect
        var reached=SystemClock.elapsedRealtime()>=timer.due
        while(isActive){
            val now=SystemClock.elapsedRealtime()
            restElapsed=((now-timer.start)/1000L).toInt().coerceAtLeast(0)
            if(!reached && now>=timer.due){
                reached=true
                if(RestAlerts.foreground)haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            delay(1000L-(now-timer.start).coerceAtLeast(0)%1000L)
        }
    }
    val resetRest:()->Unit={rest?.let{startRest(it.liftId)}}
    val cycleRestTarget:()->Unit={
        val presets=listOf(60,90,120,180)
        restTargetSec=presets[(presets.indexOf(restTargetSec)+1)%presets.size]
        rest?.let{schedule(it.copy(seconds=restTargetSec))}
    }
    val restRunning=rest!=null
    val imeVisible=WindowInsets.ime.getBottom(density)>0
    val hasApiKey=Config.read(ctx).key.isNotBlank()

    if(e!=null){
        BackHandler{detail=""}
        var sex by remember{mutableStateOf(t.book.sex)}
        var fav by remember{mutableStateOf(t.book.favorites)}
        Column(Modifier.fillMaxSize().background(Paper.canvas)){
            if(restRunning){
                StickyRestBar(
                    elapsed=restElapsed,
                    targetSec=restTargetSec,
                    onCycleTarget=cycleRestTarget,
                    onReset=resetRest,
                    onClose=::clearRest,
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
    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        if(diary.failed){
            Text(
                "本地写入失败，请导出记录并检查存储空间",
                style=Paper.caption,
                color=Paper.warning,
                modifier=Modifier.fillMaxWidth().background(Paper.warnFill).padding(horizontal=Paper.gutter,vertical=8.dp)
            )
        }
        if(restRunning && !(tab==0 && inlineRestVisible)){
            StickyRestBar(
                elapsed=restElapsed,
                targetSec=restTargetSec,
                onCycleTarget=cycleRestTarget,
                onReset=resetRest,
                onClose=::clearRest,
                onReturnToday=if(tab!=0) ({tab=0}) else null
            )
        }
        Box(Modifier.weight(1f)){
            holder.SaveableStateProvider(tab){
                when(tab){
                    0->Today(
                        t=t,
                        d=diary,
                        restElapsed=restElapsed,
                        restTargetSec=restTargetSec,
                        restRunning=restRunning,
                        onCycleRestTarget=cycleRestTarget,
                        onRestStart=::startRest,
                        onRestClear=::clearRest,
                        restDestination=openLift,
                        onDestinationOpened=onOpened,
                        enableAlerts=if(alertsEnabled)null else ({
                            if(android.os.Build.VERSION.SDK_INT>=33 &&
                                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED &&
                                !ctx.getSharedPreferences("notifications",0).getBoolean("asked",false)){
                                ctx.getSharedPreferences("notifications",0).edit().putBoolean("asked",true).apply()
                                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }else{
                                ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,ctx.packageName))
                            }
                        }),
                        onInlineRestVisible={inlineRestVisible=it},
                        open={fig,err->t.book.visit(fig);issue=err;detail=fig}
                    )
                    1->Atlas(
                        catalog=t.catalog,
                        book=t.book,
                        notes=diary.notes,
                        add={ex->
                            val day=t.diary.value.today
                            t.edit(day.append(Lift(ex.fig)))
                            added=ex.zh+" 已加入今日 · 查看 ›"
                        },
                        noted=t::note,
                        fullscreen={atlasFull=it},
                        statsOf={fig->diary.exerciseStats(fig)},
                        onAnalyzeCustom={ q ->
                            Config.read(ctx).analyzeCustomExercise(q, t.catalog, t.book.sex)
                        }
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
            if(added.isNotEmpty()){
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom=14.dp)
                        .shadow(if(Paper.dark) 0.dp else 10.dp, Paper.pill, ambientColor=Paper.shadow, spotColor=Paper.shadow)
                        .clip(Paper.pill)
                        .background(Paper.action)
                        .clickable{added="";tab=0}
                        .padding(horizontal=20.dp,vertical=12.dp)
                ){
                    Text(added,color=Paper.onAction,style=Paper.actionLabel.copy(fontSize=13.5.sp))
                }
            }
        }
        if(!imeVisible && (tab!=1 || !atlasFull) && !(tab==0 && inlineRestVisible)){
            Row(
                Modifier.fillMaxWidth()
                    .background(Paper.canvas)
                    .padding(horizontal=18.dp,vertical=8.dp),
                horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                listOf("训练","动作","我的").forEachIndexed { i,title->
                    val active=i==tab
                    val iconColor=if(active) Paper.ink else Paper.tick
                    val labelColor=if(active) Paper.ink else Paper.muted
                    val pillShape=RoundedCornerShape(18.dp)
                    Box(
                        Modifier.weight(1f)
                            .heightIn(min=54.dp)
                            .then(
                                if(active && !Paper.dark) Modifier.shadow(
                                    elevation=8.dp,
                                    shape=pillShape,
                                    ambientColor=Paper.shadow,
                                    spotColor=Paper.shadow
                                ) else Modifier
                            )
                            .clip(pillShape)
                            .background(if(active) Paper.elevated else Color.Transparent)
                            .semantics{selected=active;role=Role.Tab}
                            .clickable{
                                if(i==2 && tab==2) profileResetKey++
                                tab=i
                            }
                            .padding(vertical=7.dp),
                        contentAlignment=Alignment.Center
                    ){
                        Column(horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(3.dp)){
                            Canvas(Modifier.size(21.dp)){
                                fun p(x:Float,y:Float)=Offset(size.width*x,size.height*y)
                                val sw=if(active) 2.dp.toPx() else 1.7.dp.toPx()
                                val stroke=Stroke(sw,cap=StrokeCap.Round,join=StrokeJoin.Round)
                                when(i){
                                    0->{
                                        drawLine(iconColor,p(.14f,.5f),p(.86f,.5f),sw,StrokeCap.Round)
                                        drawRoundRect(iconColor,p(.18f,.24f),Size(size.width*.14f,size.height*.52f),CornerRadius(3.dp.toPx()),style=stroke)
                                        drawRoundRect(iconColor,p(.68f,.24f),Size(size.width*.14f,size.height*.52f),CornerRadius(3.dp.toPx()),style=stroke)
                                        drawLine(iconColor,p(.08f,.34f),p(.08f,.66f),sw,StrokeCap.Round)
                                        drawLine(iconColor,p(.92f,.34f),p(.92f,.66f),sw,StrokeCap.Round)
                                    }
                                    1->{
                                        drawRoundRect(iconColor,p(.16f,.16f),Size(size.width*.68f,size.height*.68f),CornerRadius(4.dp.toPx()),style=stroke)
                                        drawLine(iconColor,p(.5f,.18f),p(.5f,.82f),sw,StrokeCap.Round)
                                        drawLine(iconColor,p(.29f,.4f),p(.4f,.4f),sw*0.85f,StrokeCap.Round)
                                        drawLine(iconColor,p(.6f,.4f),p(.71f,.4f),sw*0.85f,StrokeCap.Round)
                                        drawLine(iconColor,p(.29f,.6f),p(.4f,.6f),sw*0.85f,StrokeCap.Round)
                                        drawLine(iconColor,p(.6f,.6f),p(.71f,.6f),sw*0.85f,StrokeCap.Round)
                                    }
                                    else->{
                                        drawCircle(iconColor,size.width*.17f,p(.5f,.3f),style=stroke)
                                        drawArc(
                                            iconColor,180f,180f,false,
                                            p(.16f,.56f),
                                            Size(size.width*.68f,size.height*.58f),
                                            style=stroke
                                        )
                                    }
                                }
                            }
                            Text(
                                title,
                                style=Paper.caption.copy(
                                    fontSize=11.5.sp,
                                    lineHeight=14.sp,
                                    fontWeight=if(active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color=labelColor,
                                maxLines=1
                            )
                        }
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
        initialValue=0.45f,targetValue=1f,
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

    Box(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp)){
        StudioCard(
            modifier=Modifier.fillMaxWidth(),
            shape=Paper.pill,
            containerColor=Paper.elevated,
            contentPadding=PaddingValues(start=16.dp,end=6.dp,top=2.dp,bottom=2.dp),
            elevation=if(Paper.dark) 0.dp else 8.dp
        ){
            Row(Modifier.fillMaxWidth().heightIn(min=46.dp),verticalAlignment=Alignment.CenterVertically){
                Row(
                    Modifier.weight(1f).heightIn(min=48.dp).clickable(onClick=onCycleTarget),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(
                        Modifier.size(7.dp).clip(CircleShape)
                            .background(barColor.copy(alpha=if(reached)1f else dotAlpha))
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        if(reached)"已到 ${targetSec}s · +$mins:$secs" else "休息 $mins:$secs",
                        style=Paper.number.copy(fontSize=13.5.sp,fontWeight=FontWeight.SemiBold),
                        color=if(reached)Paper.brass else Paper.ink
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(44.dp).height(4.dp).clip(Paper.pill).background(Paper.inset)){
                        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().clip(Paper.pill).background(barColor))
                    }
                }
                if(onReturnToday!=null){
                    Box(
                        Modifier.heightIn(min=44.dp).clickable(onClick=onReturnToday).padding(horizontal=8.dp),
                        contentAlignment=Alignment.Center
                    ){
                        Text("回训练",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive)
                    }
                }
                Box(
                    Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp).clickable(onClick=onReset).padding(horizontal=8.dp),
                    contentAlignment=Alignment.Center
                ){
                    Text("重置",style=Paper.caption,color=Paper.muted)
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick=onClose)
                        .semantics{contentDescription="关闭计时"},
                    contentAlignment=Alignment.Center
                ){
                    Text("×",style=Paper.subtitle,color=Paper.muted)
                }
            }
        }
    }
}
