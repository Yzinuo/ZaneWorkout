package com.zane.workout.featurecoach

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*
import kotlinx.coroutines.*

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.zane.workout.coreanatomy3d.AnatomyStage

@Composable fun Coach(t:Training,e:Exercise,back:()->Unit,initialObservation:Observation?=null,
                      initialStep:Int?=null){
    val ctx=LocalContext.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    val sex=t.book.sex
    val nodes=t.catalog.nodes.getValue(sex)
    var tags by rememberSaveable{mutableStateOf(listOf<String>())}
    var observation by rememberSaveable(e.fig){mutableStateOf(initialObservation)}
    var stepIndex by rememberSaveable(e.fig){mutableStateOf(initialStep)}
    val step=stepIndex?.let{e.lesson.faults.getOrNull(it)}
    val binding=remember(e,sex,step,nodes){
        val base=e.roles.getValue(sex)
        step?.binding(base,nodes) ?: base
    }
    val display=remember(e,sex,binding){e.copy(roles=mapOf(sex to binding.copy(symptom=true)))}
    var note by rememberSaveable{mutableStateOf("")}
    var feedback by rememberSaveable{mutableStateOf("")}
    var point by rememberSaveable{mutableStateOf<Int?>(null)}
    var marked by remember{mutableStateOf<Int?>(null)}
    var stage by rememberSaveable{mutableStateOf(false)}
    var reset by remember{mutableIntStateOf(0)}
    var flip by remember{mutableIntStateOf(0)}
    var answer by remember{mutableStateOf<Answer?>(null)}
    var busy by remember{mutableStateOf(false)}
    var follow by remember{mutableStateOf(false)}
    var alert by rememberSaveable{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var expanded by remember{mutableStateOf(false)}
    var saved by remember{mutableStateOf(false)}
    var undo by remember{mutableStateOf("")}
    val scroll=rememberScrollState()
    val unsafe=redFlag((tags+note+feedback).joinToString(" "))
    fun local(why:String)=offline(e,sex,point,why,tags,observation,step)
    fun edit(value:String){
        if(follow)feedback=value.take(500) else note=value.take(500)
    }
    val speech=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ r->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let{edit(it)}
    }
    fun submit(){
        if(busy || alert)return
        if(unsafe){alert=true;return}
        focus.clearFocus()
        val previous=if(follow)answer?.previous else null
        val input=feedback.ifBlank{"试过后仍不对"}
        busy=true
        message=""
        scope.launch {
            val next=try{
                Config.read(ctx).request(t,e,sex,point,tags,note,previous,input,observation,step)
            }catch(x:CancellationException){throw x}
            catch(_:SecurityException){local("请检查服务令牌")}
            catch(_:IllegalArgumentException){local("依据未通过核对")}
            catch(_:Exception){local("未取得服务结果")}
            busy=false
            if(next.stop){alert=true;return@launch}
            answer=next
            expanded=false
            saved=false
            follow=false
            feedback=""
            marked=null
            reset++
            stage=true
            scroll.scrollTo(0)
        }
    }
    val result=answer
    val compare=if(step!=null)result!=null && binding.compensation.isNotEmpty() else result?.compare==true
    val primeSummary=remember(sex,e.fig){nodes.summary(binding.prime)}
    Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()){
        TopBar(e.zh,primeSummary,back)
        if(unsafe && !alert)Text(STOP,style=Paper.label,color=Paper.warning,
            modifier=Modifier.fillMaxWidth().background(Paper.warnFill).padding(12.dp))
        if(alert){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(Paper.gutter),
                verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("停止训练",style=Paper.title,color=Paper.warning)
                Text(STOP,style=Paper.label.copy(fontSize=16.sp,lineHeight=25.sp),color=Color(0xFFFBF8F3),
                    modifier=Modifier.fillMaxWidth().background(Paper.warning,Paper.corner).padding(16.dp))
                OutlineAction("误触 · 返回重选"){
                    alert=false
                    tags=tags.filterNot(::redFlag)
                }
            }
            return@Column
        }
        if(stage && !follow){
            Box(Modifier.fillMaxWidth().fillMaxHeight(.29f).clipToBounds()){
                AnatomyStage(display,sex,nodes,if(result==null)point else marked,compare,false,reset,flip,true,0f,
                    onPick={id->if(!busy){
                        if(result==null)point=if(point==id)null else id
                        else marked=id
                    }},onAnimation={},overlay={},preview={Text("载入 3D",style=Paper.caption,color=Paper.muted)})
                if(compare){
                    Row(Modifier.align(Alignment.TopStart).padding(8.dp)
                        .background(Paper.canvas.copy(alpha=.76f),Paper.corner)
                        .padding(horizontal=8.dp,vertical=4.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(6.dp).background(Paper.positive))
                            Spacer(Modifier.width(4.dp))
                            Text("目标",style=Paper.caption.copy(fontSize=11.sp),color=Paper.ink)
                        }
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(6.dp).background(Paper.warning))
                            Spacer(Modifier.width(4.dp))
                            Text("对照",style=Paper.caption.copy(fontSize=11.sp),color=Paper.ink)
                        }
                    }
                }
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Box(Modifier.heightIn(min=44.dp).clickable{flip++},contentAlignment=Alignment.Center){
                        Box(Modifier.height(30.dp).clip(Paper.corner).background(Paper.elevated.copy(alpha=.90f))
                            .border(1.dp,Paper.rule,Paper.corner).padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                            Text("转面",style=Paper.caption,color=Paper.ink)
                        }
                    }
                    Box(Modifier.heightIn(min=44.dp).clickable{marked=null;reset++},contentAlignment=Alignment.Center){
                        Box(Modifier.height(30.dp).clip(Paper.corner).background(Paper.elevated.copy(alpha=.90f))
                            .border(1.dp,Paper.rule,Paper.corner).padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                            Text("复位",style=Paper.caption,color=Paper.ink)
                        }
                    }
                }
                val label=(if(result==null)point else marked)?.let{nodes[it]?.zh}
                if(label!=null){
                    Text(label,style=Paper.caption.copy(fontSize=13.sp),color=Paper.onAction,
                        modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                            .background(Paper.action,Paper.corner).padding(horizontal=10.dp,vertical=5.dp))
                }
            }
            Rule()
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)){
            val minBody=maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(scroll)){
                Column(Modifier.fillMaxWidth().heightIn(min=minBody)){
                    Column(Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=14.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)){
                        if(result==null || follow){
                            if(follow){
                                Text(result?.cues?.joinToString(" · ").orEmpty(),style=Paper.caption,color=Paper.muted)
                                Text(result?.question.orEmpty(),style=Paper.title)
                            } else {
                                Text("刚才哪里不对？",style=Paper.title)
                                Column(Modifier.fillMaxWidth().clip(Paper.corner).border(1.dp,Paper.strong,Paper.corner)){
                                    listOf("目标肌没感觉","代偿酸胀","手臂先力竭","关节不适/弹响").chunked(2).forEachIndexed { rIdx,row->
                                        if(rIdx>0)Rule()
                                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
                                            row.forEachIndexed { cIdx,tag->
                                                if(cIdx>0)Box(Modifier.width(1.dp).fillMaxHeight().background(Paper.rule))
                                                val chosen=tag in tags
                                                val warn=redFlag(tag)
                                                Box(Modifier.weight(1f).heightIn(min=52.dp)
                                                    .background(when{chosen && warn->Paper.warnFill; chosen->Paper.action; else->Paper.elevated})
                                                    .clickable{
                                                        if(!busy) {
                                                            if(warn)alert=true
                                                            tags=if(chosen)tags-tag else tags+tag
                                                        }
                                                    }.padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                                                        if(warn && !chosen){
                                                            Box(Modifier.size(6.dp).border(1.2.dp,Paper.warning,androidx.compose.foundation.shape.CircleShape))
                                                            Spacer(Modifier.width(6.dp))
                                                        }
                                                        Text(tag,style=Paper.label.copy(fontWeight=if(chosen)FontWeight.SemiBold else FontWeight.Normal),
                                                            color=when{chosen && !warn->Paper.onAction; warn->Paper.warning; else->Paper.ink},
                                                            maxLines=1,overflow=TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if(step!=null){
                                    Text("正在检查 · "+step.label,style=Paper.caption,color=Paper.positive)
                                    Text(step.why,style=Paper.label)
                                    QuietAction("改为整组自查",color=Paper.muted){if(!busy)stepIndex=null}
                                }else{
                                Text(e.lesson.question,style=Paper.subtitle)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Observation.entries.forEach { choice->
                                        OutlineAction(choice.label,observation==choice,Modifier.weight(1f),fillWidth=true){
                                            if(!busy)observation=if(observation==choice)null else choice
                                        }
                                    }
                                }
                                observation?.let{if(!unsafe)Text(e.lesson.response(it),style=Paper.label,color=Paper.positive)}
                                }
                                val selected=point
                                val plateRes=LocalPlate.current(e.fig)
                                if(stage){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Box(Modifier.size(7.dp).background(if(selected!=null)Paper.warning else Paper.positive))
                                        Spacer(Modifier.width(8.dp))
                                        if(selected!=null){
                                            Text(nodes.getValue(selected).zh,style=Paper.label,color=Paper.warning,
                                                modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                                            QuietAction("清除 ×",color=Paper.muted,align=Alignment.CenterEnd){if(!busy)point=null}
                                        } else {
                                            Text("点模型标出",style=Paper.caption,color=Paper.muted)
                                            Spacer(Modifier.width(8.dp))
                                            if(binding.compensation.isNotEmpty())QuietAction("定位"+nodes.summary(binding.compensation).substringBefore(" · "),
                                                color=Paper.brass,modifier=Modifier.weight(1f)){
                                                if(!busy){point=binding.compensation.first();reset++}
                                            }
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        QuietAction("收起 3D",color=Paper.muted,align=Alignment.CenterEnd){stage=false}
                                    }
                                } else {
                                    Box(Modifier.fillMaxWidth().height(216.dp).clip(Paper.card)
                                        .graphPaper().border(1.dp,Paper.rule,Paper.card)
                                        .clickable{stage=true},contentAlignment=Alignment.Center){
                                        if(plateRes!=0){
                                            val darkDim=remember{
                                                ColorFilter.colorMatrix(ColorMatrix().apply{setToScale(0.76f,0.73f,0.70f,1f)})
                                            }
                                            androidx.compose.foundation.Image(
                                                androidx.compose.ui.res.painterResource(plateRes),
                                                null,
                                                Modifier.size(196.dp),
                                                contentScale=androidx.compose.ui.layout.ContentScale.Fit,
                                                colorFilter=if(Paper.dark)darkDim else null
                                            )
                                        }
                                        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=10.dp)
                                            .clip(Paper.corner).background(Paper.elevated.copy(alpha=.94f))
                                            .border(1.dp,Paper.strong,Paper.corner)
                                            .padding(horizontal=12.dp,vertical=6.dp),
                                            verticalAlignment=Alignment.CenterVertically){
                                            Box(Modifier.size(6.dp).background(if(selected!=null)Paper.warning else Paper.positive))
                                            Spacer(Modifier.width(7.dp))
                                            Text(selected?.let{nodes.getValue(it).zh+" · 调整"} ?: "在 3D 模型上标出部位",
                                                style=Paper.caption.copy(fontSize=12.5.sp,fontWeight=FontWeight.SemiBold),
                                                color=if(selected!=null)Paper.warning else Paper.ink)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Box(Modifier.weight(1f)){
                                    Field(if(follow)feedback else note,if(follow)"补充仍不适之处" else "补充感受或部位"){if(!busy)edit(it)}
                                }
                                Row(Modifier.height(48.dp).clip(Paper.corner).background(Paper.elevated)
                                    .border(1.dp,Paper.strong,Paper.corner).clickable{
                                        if(!busy)try {
                                            speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN"))
                                        }catch(_:Exception){message="设备未提供语音识别，请用文字输入"}
                                    }.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(6.dp)){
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
                            if(message.isNotEmpty())Text(message,style=Paper.caption,color=Paper.warning)
                        } else {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(result.mode,style=Paper.micro,color=Paper.muted,modifier=Modifier.weight(1f))
                                QuietAction(if(stage)"收起 3D" else "展开 3D",color=Paper.muted,align=Alignment.CenterEnd){stage=!stage}
                            }
                            Column(Modifier.fillMaxWidth()){
                                result.cues.forEachIndexed{i,text->
                                    if(i>0)Rule()
                                    Row(Modifier.padding(vertical=10.dp)){
                                        Text("0"+(i+1),style=Paper.micro,color=Paper.brass,
                                            modifier=Modifier.width(28.dp).alignByBaseline())
                                        Text(text,style=Paper.title.copy(fontSize=19.sp),
                                            modifier=Modifier.weight(1f).alignByBaseline())
                                    }
                                }
                            }
                            if(observation==Observation.YES)
                                Text(e.lesson.mistake,style=Paper.label,modifier=Modifier.padding(bottom=6.dp))
                            if(step==null)Text("复查 · "+e.lesson.check,
                                style=Paper.label,color=Paper.positive)
                            if(compare){
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(Paper.corner)
                                    .background(Paper.elevated).border(1.dp,Paper.rule,Paper.corner)){
                                    listOf((if(step!=null || e.proofs.size==1)"参与对照" else "可能代偿") to binding.compensation,
                                        "目标肌" to binding.prime).forEachIndexed{i,(title,ids)->
                                        if(i==1)Box(Modifier.width(1.dp).fillMaxHeight().background(Paper.rule))
                                        Column(Modifier.weight(1f).clickable{
                                            marked=ids.first();reset++;stage=true
                                        }.padding(12.dp)){
                                            Row(verticalAlignment=Alignment.CenterVertically){
                                                Box(Modifier.size(6.dp).background(if(i==0)Paper.warning else Paper.positive))
                                                Spacer(Modifier.width(6.dp))
                                                Text(title,style=Paper.caption,color=if(i==0)Paper.warning else Paper.positive)
                                            }
                                            Text(nodes.summary(ids)+" ›",style=Paper.label,color=Paper.ink,
                                                modifier=Modifier.padding(top=4.dp))
                                        }
                                    }
                                }
                            } else {
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clip(Paper.corner)
                                    .background(Paper.elevated).border(1.dp,Paper.rule,Paper.corner),
                                    verticalAlignment=Alignment.CenterVertically){
                                    Row(Modifier.weight(1f).heightIn(min=48.dp)
                                        .clickable{marked=binding.prime.first();reset++;stage=true}
                                        .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                                        Box(Modifier.size(6.dp).background(Paper.positive))
                                        Spacer(Modifier.width(8.dp))
                                        Text(nodes.summary(binding.prime),style=Paper.label,color=Paper.ink,
                                            maxLines=1,overflow=TextOverflow.Ellipsis)
                                    }
                                    if(binding.compensation.isNotEmpty()){
                                        VerticalRule(24.dp)
                                        Box(Modifier.heightIn(min=48.dp)
                                        .clickable{marked=binding.compensation.first();reset++;stage=true}
                                        .padding(horizontal=12.dp),contentAlignment=Alignment.Center){
                                            Text("＋ 标出代偿",style=Paper.caption,color=Paper.muted)
                                        }
                                    }
                                }
                            }
                            Rule()
                            val sources=(listOf(e.lesson.reading.source.removeSuffix(".pdf"))+result.citations.map{it.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub")}).distinct()
                            val citTitle=if(sources.isNotEmpty()) sources.take(2).joinToString(" · ") else "教材依据"
                            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{expanded=!expanded},
                                verticalAlignment=Alignment.CenterVertically){
                                Text(citTitle,style=Paper.caption.copy(fontSize=13.sp),
                                    color=Paper.muted,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                                Text(if(expanded)"收起 ▴" else "展开 ▾",style=Paper.caption.copy(fontSize=13.sp),color=Paper.ink)
                            }
                            if(expanded){
                                Text(result.reason,style=Paper.label)
                                Text(e.lesson.reading.scope+" · 教材要旨",style=Paper.caption,color=Paper.positive,modifier=Modifier.padding(top=10.dp))
                                Text(e.lesson.reading.summary,style=Paper.label)
                                Text(e.lesson.reading.reference,style=Paper.caption,color=Paper.muted)
                                result.citations.forEach{cit->
                                    val cleanSrc=cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub")
                                    Text(listOf(cleanSrc,cit.locator,cit.section).filter{it.isNotBlank()}.joinToString(" · "),
                                        style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                                        color=Paper.brass,modifier=Modifier.padding(top=6.dp))
                                    Text(cit.excerpt,style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Rule()
                    Column(Modifier.fillMaxWidth().background(Paper.elevated)
                        .padding(horizontal=Paper.gutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        if(result==null || follow){
                            PrimaryAction(when{busy->"核对中…";follow->"提交追问";else->"获取微调口令"},
                                Modifier.fillMaxWidth(),enabled=!busy){submit()}
                            if(follow){
                                QuietAction("返回上轮",align=Alignment.Center,modifier=Modifier.fillMaxWidth()){if(!busy)follow=false}
                            } else {
                                val openCoach=LocalCoach.current
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    QuietAction("仅查本机教材",color=Paper.ink,align=Alignment.Center,modifier=Modifier.weight(1f)){
                                        if(unsafe)alert=true
                                        else if(!busy){answer=local("本机");marked=null;reset++;stage=true;scrollToTop(scope,scroll)}
                                    }
                                    VerticalRule(16.dp)
                                    QuietAction("跨全书自由提问 ›",color=Paper.muted,align=Alignment.Center,modifier=Modifier.weight(1f)){
                                        if(!busy)openCoach("ask:"+e.zh)
                                    }
                                }
                            }
                        } else {
                            if(saved){
                                PrimaryAction("回到下一组",Modifier.fillMaxWidth(),onClick=back)
                                QuietAction("已存入我的口令 · 撤销",color=Paper.muted,align=Alignment.Center,modifier=Modifier.fillMaxWidth()){
                                    if(!redFlag(undo)){
                                        t.book.save(e.fig,undo)
                                        t.note(e.fig,undo)
                                        saved=false
                                    }
                                }
                            } else {
                                PrimaryAction("试了一组 · 有感觉了",Modifier.fillMaxWidth(),enabled=!redFlag(result.cues.joinToString(" "))){
                                    val cue=result.cues.joinToString(" · ")
                                    undo=t.book.note(e.fig)
                                    t.book.save(e.fig,cue)
                                    t.note(e.fig,cue)
                                    saved=true
                                }
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    if(result.previous!=null){
                                        QuietAction("还是不对 · 继续追问",color=Paper.ink,align=Alignment.Center,modifier=Modifier.weight(1f)){
                                            follow=true;scrollToTop(scope,scroll)
                                        }
                                        VerticalRule(18.dp)
                                    }
                                    QuietAction("重新选择感受",align=Alignment.Center,modifier=Modifier.weight(1f)){
                                        answer=null;feedback="";saved=false;expanded=false;scrollToTop(scope,scroll)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun scrollToTop(scope:CoroutineScope,scroll:ScrollState){scope.launch{scroll.scrollTo(0)}}
