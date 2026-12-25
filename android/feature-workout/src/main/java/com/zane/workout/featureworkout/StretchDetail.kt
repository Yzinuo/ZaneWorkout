package com.zane.workout.featureworkout

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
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
        Text(s.dose,style=Paper.number.copy(fontSize=14.sp),color=Paper.muted)
    }
    Row(Modifier.fillMaxWidth().padding(top=2.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(7.dp).background(Paper.positive))
        Spacer(Modifier.width(6.dp))
        Text(s.group,style=Paper.caption.copy(fontSize=13.sp),color=Paper.positive,modifier=Modifier.weight(1f))
        if(alternate!=null){
            QuietAction("换姿势 ⇄",color=Paper.ink,align=Alignment.CenterEnd){s=alternate}
        }
    }

    val stageHeight=(LocalConfiguration.current.screenHeightDp*.39f).coerceIn(240f,340f).dp
    val paperBg=if(Paper.dark) Color(0xFFF3EFE6) else Color(0xFFFFFFFF)
    Box(
        Modifier.fillMaxWidth().height(stageHeight)
            .clip(Paper.card)
            .background(paperBg)
            .border(1.dp,Paper.rule,Paper.card)
            .clickable(enabled=plate!=null){zoomed=true},
        contentAlignment=Alignment.Center
    ){
        val img=plate
        if(img!=null){
            Image(
                bitmap=img,
                contentDescription=s.title+"动作与牵拉肌群示范图",
                contentScale=ContentScale.Fit,
                modifier=Modifier.fillMaxSize().padding(8.dp)
            )
            Text(
                "点图放大",
                style=Paper.micro.copy(fontSize=10.5.sp),
                color=Color(0xFF5D554A),
                modifier=Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .background(Color(0xE8FAF7F1),Paper.corner)
                    .border(1.dp,Color(0xFFD6CEC0),Paper.corner)
                    .padding(horizontal=7.dp,vertical=3.dp)
            )
        } else {
            Text("载入示范图…",style=Paper.caption,color=Paper.muted)
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(top=14.dp,bottom=8.dp)){
        Text(s.cue,style=MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(10.dp))
        val warn=s.warning.trimEnd('。',' ')
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top){
            Box(Modifier.padding(top=3.dp).width(2.dp).height(16.dp).background(Paper.warning))
            Spacer(Modifier.width(8.dp))
            Text("$warn。痛感即停。",style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),color=Paper.warning)
        }
        Spacer(Modifier.height(12.dp));Rule()
        val ref=s.source.replace(Regex("\\s*·\\s*第\\s*(\\d+)\\s*页")," p.$1")
        Text("$ref · 关节活动表 p.${s.jointPage}",style=Paper.caption,color=Paper.muted,
            modifier=Modifier.padding(top=8.dp))
        if(onToggleDone!=null || onNext!=null){
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(onToggleDone!=null){
                    OutlineAction(
                        text=if(done)"✓ 已完成" else "标记完成",
                        selected=done,
                        activeColor=Paper.positive,
                        visualHeight=48.dp,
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
                        .background(Color(0xFFFAF7F1),Paper.card)
                        .graphicsLayer(
                            scaleX=scale,
                            scaleY=scale,
                            translationX=offset.x,
                            translationY=offset.y
                        )
                        .padding(8.dp)
                )
            }
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .statusBarsPadding().padding(horizontal=16.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                Text(title,style=Paper.subtitle,color=Color(0xFFF3EFE6),modifier=Modifier.weight(1f))
                Text(
                    "关闭",
                    style=Paper.label,
                    color=Color(0xFFF3EFE6),
                    modifier=Modifier.heightIn(min=48.dp).clickable(onClick=close)
                        .padding(horizontal=12.dp,vertical=12.dp)
                )
            }
            Text(
                "双指缩放 · 双击放大或复原",
                style=Paper.caption,
                color=Color(0xFFBBB2A2),
                modifier=Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom=18.dp)
            )
        }
    }
}
