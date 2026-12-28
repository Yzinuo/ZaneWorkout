package com.zane.workout.coreanatomy3d

import android.util.Log
import android.view.TextureView
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.*

@Composable fun AnatomyStage(
    exercise:Exercise, sex:String, nodes:Map<Int,Node>, selected:Int?, error:Boolean, peel:Boolean,
    reset:Int, flip:Int, autoReveal:Boolean, progress:Float, onPick:(Int)->Unit, onAnimation:(Boolean)->Unit,
    overlay:@Composable BoxScope.()->Unit, preview:@Composable ()->Unit, provider:AnatomyAssetProvider=CompleteAnatomy,
    enableClips:Boolean=false,moving:Boolean=false,onReady:(Boolean)->Unit={},playhead:(()->Float)?=null,
    markedCompensating:Set<Int> = emptySet(),markedDiscomfort:Set<Int> = emptySet(),
    showForceLines:Boolean=false
) {
    val context=LocalContext.current
    var active by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val lifecycle=(context as? LifecycleOwner)?.lifecycle
        val observer=object:DefaultLifecycleObserver {
            override fun onStart(owner:LifecycleOwner){active=true}
            override fun onStop(owner:LifecycleOwner){active=false}
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(active){if(!active)onReady(false)}
    var attempt by remember { mutableIntStateOf(0) }
    var fallback by remember(exercise.fig,sex){mutableStateOf(false)}
    val motion=exercise.motion?.takeIf{enableClips && provider===CompleteAnatomy && !fallback}
    val mode=moving && motion!=null
    val source=if(mode)ArticulatedAnatomy else provider
    if(active) key(exercise.fig,attempt,sex,fallback,Paper.dark) {
        var stage by remember { mutableStateOf<Specimen?>(null) }
        var anchor by remember{mutableStateOf<Offset?>(null)}
        var pullLine by remember{mutableStateOf<PullLine?>(null)}
        var loading by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        val pick by rememberUpdatedState(onPick)
        val ready by rememberUpdatedState(onReady)
        val time by rememberUpdatedState(playhead ?: {progress})
        val reveal by rememberUpdatedState(autoReveal)
        val selection by rememberUpdatedState(Triple(selected,error,peel))
        val markedSets by rememberUpdatedState(markedCompensating to markedDiscomfort)
        var attached by remember { mutableStateOf(false) }
        LaunchedEffect(Unit){ repeat(2){withFrameNanos { }};attached=true }
        Box(Modifier.fillMaxSize().graphPaper(),contentAlignment=Alignment.Center) {
            if(attached) AndroidView(factory={ ctx ->
                TextureView(ctx).also {
                    it.isOpaque=false
                    stage=Specimen(it,provider,exercise.motionFig,nodes,exercise.roles.getValue(sex),{n->pick(n)},{point->anchor=point},motion,{loading=false},{pl->pullLine=pl})
                }
            },modifier=Modifier.fillMaxSize()
                .semantics {
                    contentDescription="三维解剖模型，拖动旋转，双指缩放，轻点标记"
                    customActions=listOf(
                        CustomAccessibilityAction("观察正面"){ stage?.orient(0);true },
                        CustomAccessibilityAction("观察背面"){ stage?.orient(180);true },
                        CustomAccessibilityAction("放大"){ stage?.rotate(0f,0f,1.35f);true },
                        CustomAccessibilityAction("缩小"){ stage?.rotate(0f,0f,.75f);true }
                    )
                }
                .pointerInput(Unit){detectTransformGestures { _,pan,zoom,_ -> stage?.rotate(pan.x/density,pan.y/density,zoom) }}
                .pointerInput(Unit){detectTapGestures { if(!loading)stage?.pick(it.x,it.y) }})
            if(loading)preview() else overlay()
            if(showForceLines && !loading) {
                pullLine?.let { pl ->
                    Canvas(Modifier.fillMaxSize()) {
                        val o = pl.origin
                        val ins = pl.insertion
                        val dx = ins.x - o.x
                        val dy = ins.y - o.y
                        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (len > 18f) {
                            val ux = dx / len
                            val uy = dy / len
                            val col = if (pl.phase == MusclePhase.ECCENTRIC) Paper.assist else Paper.prime
                            // Halo + fiber line
                            drawLine(Color.White.copy(alpha = 0.85f), o, ins, 4.5.dp.toPx(), StrokeCap.Round)
                            drawLine(
                                col, o, ins, 2.4.dp.toPx(), StrokeCap.Round,
                                pathEffect = if (pl.phase == MusclePhase.ECCENTRIC) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
                            )
                            // Origin hollow dot & Insertion filled dot
                            drawCircle(Color.White, 6.dp.toPx(), o)
                            drawCircle(col, 4.5.dp.toPx(), o, style = Stroke(2.dp.toPx()))
                            drawCircle(Color.White, 6.dp.toPx(), ins)
                            drawCircle(col, 4.5.dp.toPx(), ins)

                            // Dual directional arrowheads showing shortening (inward) vs lengthening (outward)
                            fun arrow(tip:Offset, dirX:Float, dirY:Float) {
                                val a = atan2(dirY.toDouble(), dirX.toDouble())
                                val sz = 8.dp.toPx()
                                val left = Offset(tip.x - sz * cos(a - 0.55).toFloat(), tip.y - sz * sin(a - 0.55).toFloat())
                                val right = Offset(tip.x - sz * cos(a + 0.55).toFloat(), tip.y - sz * sin(a + 0.55).toFloat())
                                val path = Path().apply { moveTo(tip.x, tip.y); lineTo(left.x, left.y); lineTo(right.x, right.y); close() }
                                drawPath(path, col)
                            }
                            val mid1 = Offset(o.x + dx * 0.38f, o.y + dy * 0.38f)
                            val mid2 = Offset(o.x + dx * 0.62f, o.y + dy * 0.62f)
                            if (pl.phase == MusclePhase.ECCENTRIC) {
                                arrow(Offset(o.x + dx * 0.24f, o.y + dy * 0.24f), -ux, -uy)
                                arrow(Offset(o.x + dx * 0.76f, o.y + dy * 0.76f), ux, uy)
                            } else {
                                arrow(mid1, ux, uy)
                                arrow(mid2, -ux, -uy)
                            }
                        }
                    }
                }
            }
            if(selected!=null && !loading) Canvas(Modifier.fillMaxSize()) {
                anchor?.let { p->
                    if(p.x in 0f..size.width && p.y in 0f..size.height){
                        val end=Offset(size.width/2,size.height-38.dp.toPx())
                        drawLine(Paper.ink,p,end,2.dp.toPx())
                        drawLine(Paper.elevated,p,end,1.dp.toPx())
                        drawCircle(Paper.ink,8.dp.toPx(),p,style=Stroke(3.dp.toPx()))
                        drawCircle(Paper.elevated,8.dp.toPx(),p,style=Stroke(1.5.dp.toPx()))
                    }
                }
            }
            if(failed) Stamp("模型加载失败 · 重试",true){attempt++}
        }
        DisposableEffect(Unit){ onDispose { val s = stage; stage = null; s?.destroy() } }
        val current=stage
        LaunchedEffect(current,sex,mode) {
            val engine=current ?: return@LaunchedEffect
            // The engine belongs to the Android UI thread. A test dispatcher can otherwise
            // resume this effect on the file-reading worker after buffer mapping.
            withContext(AndroidUiDispatcher.Main) {
                anchor=null
                ready(false)
                onAnimation(motion!=null)
                engine.mode(mode)
                val loaded=engine.count(mode)
                loading=loaded==0
                try {
                    for((index,path) in source.paths(sex,exercise.motionFig).withIndex()) {
                        if(index<loaded)continue
                        val buffer=withContext(Dispatchers.IO){source.buffer(context,path)}
                        if(index>0 && !mode) {
                            // Let the muscle image replace the preview before adding the skeleton.
                            withTimeoutOrNull(3000) {
                                while(loading) withFrameNanos { engine.render(it,time()) }
                            }
                            repeat(10){withFrameNanos {engine.render(it,time())}}
                        }
                        ensureActive()
                        engine.mode(mode)
                        engine.append(buffer)
                        selection.let{engine.choose(it.first,it.second,it.third,index==0,reveal,markedSets.first,markedSets.second)}
                        onAnimation(motion!=null || engine.animated)
                        repeat(3) { withFrameNanos { engine.render(it,time()) } }
                    }
                    if(mode){
                        // The first visible surface can still contain a queued static pose.
                        // Start the timeline only after the complete rig reached the GPU.
                        withTimeoutOrNull(10000) {
                            while(!engine.motionReady()) withFrameNanos { engine.render(it,time()) }
                        }
                        loading=false
                    }
                    ready(true)
                    // Keep preview visible until onSurfaceTextureUpdated fires (prevents blank transparent stage)
                    while(isActive) withFrameNanos { engine.render(it,time()) }
                } catch(e:CancellationException){throw e}
                catch(e:Exception){
                    Log.e("Atlas","Loading failed",e)
                    if(mode){fallback=true;onAnimation(false)}
                    else {loading=false;failed=true}
                }
            }
        }
        LaunchedEffect(flip){ if(flip>0)stage?.flip() }
        val binding=exercise.roles.getValue(sex)
        LaunchedEffect(error,reset,mode,current,binding){
            current?.bind(binding)
            stage?.mode(mode)
            stage?.choose(selected,error,peel,true,autoReveal,markedCompensating,markedDiscomfort)
        }
        LaunchedEffect(showForceLines,current){ stage?.setForceLines(showForceLines) }
        LaunchedEffect(selected,peel,autoReveal,markedCompensating,markedDiscomfort){
            stage?.choose(selected,error,peel,false,autoReveal,markedCompensating,markedDiscomfort)
        }
    }
}
