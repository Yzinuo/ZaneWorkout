package com.zane.workout.featureworkout

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val stretchPlateCache = LruCache<String, ImageBitmap>(8)

@Composable internal fun StretchDetail(
    t:Training,
    start:Stretch,
    done:Boolean=false,
    onToggleDone:(()->Unit)?=null,
    onNext:(()->Unit)?=null,
    nextLabel:String="下一项 ›"
){
    var s by remember(start) { mutableStateOf(start) }
    var zoomed by remember(s) { mutableStateOf(false) }
    val assets=LocalContext.current.assets
    val alternate=t.stretches.firstOrNull {it.family==s.family && it!=s}
    val plate by produceState<ImageBitmap?>(stretchPlateCache.get(s.id),s.id){
        stretchPlateCache.get(s.id)?.let { value=it; return@produceState }
        value=withContext(Dispatchers.IO){
            runCatching {
                assets.open("stretches/${s.id}.webp").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()?.also { stretchPlateCache.put(s.id,it) }
        }
    }

    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(s.title,style=Paper.title,modifier=Modifier.weight(1f))
        Box(
            Modifier.clip(Paper.pill).background(Paper.inset).padding(horizontal=10.dp,vertical=4.dp)
        ){
            Text(s.dose,style=Paper.number.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(7.dp).clip(CircleShape).background(Paper.positive))
        Spacer(Modifier.width(7.dp))
        Text(s.group,style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive,modifier=Modifier.weight(1f))
        if(alternate!=null){
            QuietAction("换姿势 ⇄",color=Paper.ink,align=Alignment.CenterEnd){s=alternate}
        }
    }

    val stageHeight=(LocalConfiguration.current.screenHeightDp*.39f).coerceIn(240f,340f).dp
    val paperBg=if(Paper.dark) Color(0xFFF3EFE6) else Color(0xFFFFFFFF)
    StudioCard(
        modifier=Modifier.fillMaxWidth().height(stageHeight),
        shape=Paper.card,
        containerColor=paperBg,
        contentPadding=PaddingValues(0.dp),
        elevation=if(Paper.dark) 0.dp else 8.dp,
        onClick=if(plate!=null) ({zoomed=true}) else null
    ){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            val img=plate
            if(img!=null){
                Image(
                    bitmap=img,
                    contentDescription=s.title+"动作与牵拉肌群示范图",
                    contentScale=ContentScale.Fit,
                    modifier=Modifier.fillMaxSize().padding(10.dp)
                )
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(10.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xECFAF7EE))
                        .semantics { contentDescription = "放大示范图" },
                    contentAlignment=Alignment.Center
                ){
                    Canvas(Modifier.size(14.dp)){
                        val sw=1.6.dp.toPx()
                        val col=Color(0xFF5D554A)
                        // Top-right expand arrow
                        drawLine(col, Offset(size.width*.55f, size.height*.45f), Offset(size.width*.92f, size.height*.08f), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width*.62f, size.height*.08f), Offset(size.width*.92f, size.height*.08f), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width*.92f, size.height*.08f), Offset(size.width*.92f, size.height*.38f), sw, StrokeCap.Round)
                        // Bottom-left expand arrow
                        drawLine(col, Offset(size.width*.45f, size.height*.55f), Offset(size.width*.08f, size.height*.92f), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width*.08f, size.height*.62f), Offset(size.width*.08f, size.height*.92f), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width*.08f, size.height*.92f), Offset(size.width*.38f, size.height*.92f), sw, StrokeCap.Round)
                    }
                }
            } else {
                Text("载入示范图…",style=Paper.caption,color=Paper.muted)
            }
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(top=16.dp,bottom=8.dp)){
        Text(s.cue,style=MaterialTheme.typography.bodyLarge,color=Paper.ink)
        Spacer(Modifier.height(12.dp))
        val warn=s.warning.trimEnd('。',' ')
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(Paper.warnFill)
                .padding(horizontal=12.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Box(Modifier.size(6.dp).clip(CircleShape).background(Paper.warning))
            Spacer(Modifier.width(8.dp))
            Text("$warn。痛感即停。",style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.warning)
        }
        Spacer(Modifier.height(12.dp))
        val ref=s.source.replace(Regex("\\s*·\\s*第\\s*(\\d+)\\s*页")," p.$1")
        Text("$ref · 关节活动表 p.${s.jointPage}",style=Paper.caption,color=Paper.tertiary)
        if(onToggleDone!=null || onNext!=null){
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)){
                if(onToggleDone!=null){
                    OutlineAction(
                        text=if(done)"✓ 已完成" else "标记完成",
                        selected=done,
                        activeColor=Paper.positive,
                        visualHeight=50.dp,
                        modifier=Modifier.weight(1f),
                        fillWidth=true,
                        onClick=onToggleDone
                    )
                }
                if(onNext!=null){
                    PrimaryAction(nextLabel,Modifier.weight(1f),onClick=onNext)
                }
            }
        }
    }

    if(zoomed && plate!=null){
        StretchLightbox(title=s.title,image=plate!!,close={zoomed=false})
    }
}

@Composable private fun StretchLightbox(title:String,image:ImageBitmap,close:()->Unit){
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest=close,
        properties=DialogProperties(usePlatformDefaultWidth=false)
    ){
        Box(
            Modifier.fillMaxSize()
                .background(Color(0xF5141210))
                .pointerInput(Unit){
                    detectTransformGestures { _,pan,zoom,_ ->
                        val next=(scale*zoom).coerceIn(1f,3.5f)
                        scale=next
                        offset=if(next<=1.01f) Offset.Zero else offset+pan
                    }
                }
                .pointerInput(Unit){
                    detectTapGestures(
                        onDoubleTap={
                            if(scale>1.2f){scale=1f;offset=Offset.Zero} else scale=2.2f
                        }
                    )
                }
        ){
            Box(
                Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=68.dp),
                contentAlignment=Alignment.Center
            ){
                Image(
                    bitmap=image,
                    contentDescription=title,
                    contentScale=ContentScale.Fit,
                    modifier=Modifier.fillMaxSize()
                        .clip(Paper.card)
                        .background(Color(0xFFFAF7EE))
                        .graphicsLayer(
                            scaleX=scale,
                            scaleY=scale,
                            translationX=offset.x,
                            translationY=offset.y
                        )
                        .padding(10.dp)
                )
            }
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .statusBarsPadding().padding(horizontal=16.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                Text(title,style=Paper.subtitle,color=Color(0xFFFAF7EE),modifier=Modifier.weight(1f))
                Text(
                    "关闭",
                    style=Paper.label,
                    color=Color(0xFFFAF7EE),
                    modifier=Modifier.heightIn(min=48.dp).clickable(onClick=close)
                        .padding(horizontal=12.dp,vertical=12.dp)
                )
            }
        }
    }
}
