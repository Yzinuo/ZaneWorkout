package com.zane.workout.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*

import com.zane.workout.featureatlas.*
import com.zane.workout.featureworkout.Today
import com.zane.workout.featurecoach.*
import com.zane.workout.featuresettings.Profile
import kotlinx.coroutines.*

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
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
                            val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)t.refreshDate()}
                            lifecycle.addObserver(observer)
                            onDispose{lifecycle.removeObserver(observer)}
                        }
                        var route by rememberSaveable { mutableStateOf("") }
                        val saved=rememberSaveableStateHolder()
                        val back={route=""}
                        BackHandler(enabled=route.isNotEmpty(),onBack=back)
                        CompositionLocalProvider(LocalCoach provides {route=it}){
                            when{
                                route=="" -> saved.SaveableStateProvider("home"){ Home(t) }
                                route=="settings" -> CoachSettings(back)
                                route=="ask" -> BookAsk(back=back)
                                route.startsWith("ask:") -> BookAsk(exerciseName=route.removePrefix("ask:"),back=back)
                                else -> Coach(t,t.exercises.getValue(route),back)
                            }
                        }
                    }else if(data?.isFailure==true){
                        android.util.Log.e("Training","Open failed",data?.exceptionOrNull())
                        Stamp("未能打开训练记录 · 重试",true){retry++}
                    }else Text("Vesalius",style=Paper.title.copy(fontFamily=Paper.latin))
                }
            }
        }
    }
}

@Composable private fun Home(t:Training){
    val ctx=LocalContext.current
    val diary by t.diary.collectAsState()
    var tab by rememberSaveable{mutableIntStateOf(0)}
    var detail by rememberSaveable{mutableStateOf("")}
    var issue by rememberSaveable{mutableStateOf(false)}
    var atlasFull by rememberSaveable{mutableStateOf(false)}
    val holder=rememberSaveableStateHolder()
    val e=t.exercises[detail]
    var added by rememberSaveable{mutableStateOf("")}
    LaunchedEffect(t){
        withContext(AndroidUiDispatcher.Main){
            while(isActive){t.refreshDate();delay(30000)}
        }
    }
    LaunchedEffect(added){if(added.isNotBlank()){delay(2600);added=""}}
    if(e!=null){
        BackHandler{detail=""}
        var sex by remember{mutableStateOf(t.book.sex)}
        var fav by remember{mutableStateOf(t.book.favorites)}
        Detail(e,t.catalog.nodes.getValue(sex),sex,t.book,if(issue)e.guides.indexOfFirst{it.compare} else null,e.fig in fav,
            toggleFavorite={fav=if(e.fig in fav)fav-e.fig else fav+e.fig;t.book.favorites=fav},
            switch={sex=if(sex=="Male")"Female" else "Male";t.book.sex=sex},back={detail=""},noted=t::note)
        return
    }
    BackHandler(enabled=tab!=0){tab=0;atlasFull=false}
    Column(Modifier.fillMaxSize()){
        if(diary.failed)Text("本地写入失败，请导出记录并检查存储空间",style=Paper.label,color=Paper.warning)
        Box(Modifier.weight(1f)){
            holder.SaveableStateProvider(tab){
                when(tab){
                    0->Today(t,diary){fig,err->t.book.visit(fig);issue=err;detail=fig}
                    1->Atlas(t.catalog,add={ex->
                        val day=t.diary.value.today
                        t.edit(day.copy(lifts=day.lifts+Lift(ex.fig)))
                        added=ex.zh+" 已加入今日 · 查看 ›"
                    },noted=t::note,fullscreen={atlasFull=it})
                    2->Profile(t,diary,onSync={
                        try {
                            val res=Config.read(ctx).syncWorkouts(t)
                            "已同步 · 上传 ${res.uploaded} 项 · 云端共 ${res.total} 天"
                        } catch(_:SecurityException){ "请先在「AI 后端服务」填写正确的服务令牌" }
                        catch(_:Exception){ "未能连接云端服务，本地记录已保留" }
                    },onOpenExercise={fig->t.book.visit(fig);issue=false;detail=fig},onGoToday={tab=0})
                }
            }
            if(added.isNotEmpty())Text(added,modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=12.dp)
                .background(Paper.action,Paper.corner).clickable{added="";tab=0}
                .padding(horizontal=16.dp,vertical=12.dp),color=Paper.onAction,style=Paper.actionLabel)
        }
        if(tab!=1 || !atlasFull){
            Rule(true)
            Row(Modifier.fillMaxWidth().background(Paper.elevated).imePadding()){
                listOf("今日训练","动作解剖库","我的").forEachIndexed { i,title->
                    val active=i==tab
                    val color=if(active)Paper.ink else Paper.muted
                    Column(Modifier.weight(1f).semantics{selected=active;role=Role.Tab}.clickable{tab=i}
                        .heightIn(min=58.dp),horizontalAlignment=Alignment.CenterHorizontally){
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