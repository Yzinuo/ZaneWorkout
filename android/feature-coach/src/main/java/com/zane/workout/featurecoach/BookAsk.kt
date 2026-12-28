package com.zane.workout.featurecoach

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.STOP
import com.zane.workout.coredatabase.redFlag
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable fun BookAsk(exerciseName:String="",localDigest:()->String={""},back:()->Unit){
    val ctx=LocalContext.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    val scroll=rememberScrollState()
    var query by rememberSaveable{mutableStateOf("")}
    var includeHistory by rememberSaveable{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var errorMsg by remember{mutableStateOf("")}
    var answer by remember{mutableStateOf<RagAnswer?>(null)}
    var expandedIdx by remember{mutableStateOf<Set<Int>>(emptySet())}

    val starters=remember {
        listOf("减脂期蛋白怎么吃","如何安排渐进超负荷","背阔肌发力原理","训练后拉伸时机")
    }

    fun submit(raw:String=query){
        val text=raw.trim()
        if(text.isEmpty() || busy)return
        focus.clearFocus()
        query=text
        errorMsg=""
        if(redFlag(text)){
            answer=RagAnswer(safetyAlert=STOP,mode="safety")
            return
        }
        busy=true
        scope.launch {
            val res=try {
                Result.success(Config.read(ctx).askRag(text,exerciseName,includeHistory,if(includeHistory)localDigest() else ""))
            } catch(x:CancellationException){ throw x }
            catch(_:SecurityException){ Result.failure(Exception("请前往「我的 → 设置 → AI 与云端服务」检查服务令牌")) }
            catch(e:Exception){ Result.failure(Exception("未能连接云端 RAG 服务，请检查网络或服务地址")) }
            busy=false
            res.onSuccess {
                answer=it
                expandedIdx=emptySet()
                scroll.scrollTo(0)
            }.onFailure {
                errorMsg=it.message ?: "请求失败"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()){
        TopBar("全书问答",exerciseName,back)
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal=Paper.gutter,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)
        ){
            StudioCard(modifier=Modifier.fillMaxWidth()){
                BasicTextField(
                    value=query,
                    onValueChange={query=it.take(600);errorMsg=""},
                    cursorBrush=SolidColor(Paper.action),
                    modifier=Modifier.fillMaxWidth().heightIn(min=88.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Paper.inset)
                        .padding(14.dp),
                    textStyle=Paper.label.copy(color=Paper.ink,fontSize=15.sp,lineHeight=22.sp),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={submit()}),
                    decorationBox={inner->
                        Box(contentAlignment=Alignment.TopStart){
                            if(query.isEmpty()) Text("输入训练、解剖或营养问题…",style=Paper.label,color=Paper.muted)
                            inner()
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                ){
                    OutlineAction(
                        text=if(includeHistory)"✓ 结合近 28 天" else "结合近 28 天",
                        selected=includeHistory,
                        activeColor=Paper.positive
                    ){ includeHistory=!includeHistory }
                    Spacer(Modifier.weight(1f))
                    PrimaryAction(if(busy)"检索中…" else "查询",enabled=!busy && query.isNotBlank()){
                        submit()
                    }
                }
                if(errorMsg.isNotEmpty()){
                    Text(errorMsg,style=Paper.caption,color=Paper.warning,modifier=Modifier.padding(top=8.dp))
                }
            }

            if(answer==null){
                SectionEyebrow("快捷提问")
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    starters.forEach{s->
                        Chip(s,textColor=Paper.ink){ submit(s) }
                    }
                }
            } else {
                val res=answer!!
                if(res.safetyAlert!=null){
                    StudioCard(modifier=Modifier.fillMaxWidth(),containerColor=Paper.warning,elevation=0.dp){
                        Text("安全停练提示",style=Paper.title,color=Color.White)
                        Spacer(Modifier.height(6.dp))
                        Text(res.safetyAlert,style=Paper.label.copy(lineHeight=22.sp),color=Color.White)
                    }
                } else {
                    StudioCard(modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            Text("回答",style=Paper.eyebrow,color=Paper.positive)
                            val badge=when(res.mode){
                                "model"->"DeepSeek · 全书 RAG"
                                "fallback"->"回退 · 本地检索"
                                else->"本地教材检索"
                            }
                            Text(badge,style=Paper.micro,color=Paper.tertiary)
                        }
                        if(res.workoutDigest.isNotBlank()){
                            Spacer(Modifier.height(10.dp))
                            Text(
                                res.workoutDigest,
                                style=Paper.caption,
                                color=Paper.muted,
                                modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Paper.inset).padding(10.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(res.answer,style=Paper.label.copy(fontSize=15.sp,lineHeight=24.sp),color=Paper.ink)

                        if(res.keyPoints.isNotEmpty()){
                            Spacer(Modifier.height(12.dp))
                            res.keyPoints.forEachIndexed{i,pt->
                                if(i>0) Rule()
                                Row(Modifier.padding(vertical=10.dp)){
                                    Text("0"+(i+1),style=Paper.micro.copy(fontWeight=FontWeight.SemiBold),color=Paper.positive,
                                        modifier=Modifier.width(28.dp).alignByBaseline())
                                    Text(pt,style=Paper.label.copy(fontSize=14.sp,lineHeight=21.sp),
                                        modifier=Modifier.weight(1f).alignByBaseline())
                                }
                            }
                        }
                    }

                    if(res.citations.isNotEmpty()){
                        SectionEyebrow("出处 · ${res.citations.size} 段")
                        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                            res.citations.forEachIndexed{idx,cit->
                                if(idx>0) Rule()
                                val open=idx in expandedIdx
                                Column(Modifier.fillMaxWidth().clickable{
                                    expandedIdx=if(open) expandedIdx-idx else expandedIdx+idx
                                }.padding(vertical=10.dp)){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Text(
                                            cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub"),
                                            style=Paper.subtitle.copy(fontSize=14.5.sp),
                                            color=Paper.ink,
                                            modifier=Modifier.weight(1f),
                                            maxLines=1,
                                            overflow=TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(if(open)"收起 ▴" else "${cit.locator} ▾",style=Paper.micro,color=Paper.positive)
                                    }
                                    if(cit.section.isNotBlank()){
                                        Text(cit.section,style=Paper.caption,color=Paper.muted,
                                            maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=2.dp))
                                    }
                                    if(open){
                                        Text(cit.excerpt,style=Paper.caption.copy(fontSize=13.sp,lineHeight=20.sp),
                                            color=Paper.ink,modifier=Modifier.padding(top=6.dp))
                                    }
                                }
                            }
                        }
                    }

                    if(res.followups.isNotEmpty()){
                        SectionEyebrow("继续追问")
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            res.followups.forEach{f->
                                Chip(f,textColor=Paper.ink){ submit(f) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
