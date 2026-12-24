package com.zane.workout.featurecoach

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal=Paper.gutter,vertical=14.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                BasicTextField(
                    value=query,
                    onValueChange={query=it.take(600);errorMsg=""},
                    cursorBrush=SolidColor(Paper.action),
                    modifier=Modifier.fillMaxWidth().heightIn(min=84.dp)
                        .background(Paper.inset,Paper.corner)
                        .border(1.dp,Paper.rule,Paper.corner)
                        .padding(12.dp),
                    textStyle=Paper.label.copy(color=Paper.ink,fontSize=15.sp,lineHeight=22.sp),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={submit()}),
                    decorationBox={inner->
                        Box(contentAlignment=Alignment.TopStart){
                            if(query.isEmpty())Text("输入训练、解剖或营养问题…",style=Paper.label,color=Paper.muted)
                            inner()
                        }
                    }
                )
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Chip(
                        text=if(includeHistory)"✓ 结合近 28 天训练" else "结合近 28 天训练",
                        selected=includeHistory,
                        accent=Paper.action,
                        outline=Paper.strong,
                        textColor=Paper.ink
                    ){ includeHistory=!includeHistory }
                    Spacer(Modifier.weight(1f))
                    PrimaryAction(if(busy)"检索中…" else "查询",enabled=!busy && query.isNotBlank()){
                        submit()
                    }
                }
                if(errorMsg.isNotEmpty()){
                    Text(errorMsg,style=Paper.caption,color=Paper.warning)
                }
            }

            if(answer==null){
                Rule()
                Text("快捷提问",style=Paper.caption,color=Paper.muted)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    starters.forEach{s->
                        OutlineAction(s){ submit(s) }
                    }
                }
            } else {
                val res=answer!!
                Rule(true)
                if(res.safetyAlert!=null){
                    Column(Modifier.fillMaxWidth().clip(Paper.corner).background(Paper.warning).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Text("安全停练提示",style=Paper.title,color=Color(0xFFFBF8F3))
                        Text(res.safetyAlert,style=Paper.label.copy(lineHeight=22.sp),color=Color(0xFFFBF8F3))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                        val badge=when(res.mode){
                            "model"->"DeepSeek · 全书 RAG"
                            "fallback"->"回退 · 本地检索"
                            else->"本地教材检索"
                        }
                        Text(badge,style=Paper.micro,color=Paper.muted)
                    }
                    if(res.workoutDigest.isNotBlank()){
                        Text(res.workoutDigest,style=Paper.caption,color=Paper.muted,
                            modifier=Modifier.fillMaxWidth().background(Paper.inset,Paper.corner).padding(10.dp))
                    }
                    Text(res.answer,style=Paper.label.copy(fontSize=15.sp,lineHeight=24.sp),color=Paper.ink)

                    if(res.keyPoints.isNotEmpty()){
                        Column(Modifier.fillMaxWidth()){
                            res.keyPoints.forEachIndexed{i,pt->
                                Rule()
                                Row(Modifier.padding(vertical=10.dp)){
                                    Text("0"+(i+1),style=Paper.micro,color=Paper.brass,
                                        modifier=Modifier.width(28.dp).alignByBaseline())
                                    Text(pt,style=Paper.label.copy(fontSize=14.sp,lineHeight=21.sp),
                                        modifier=Modifier.weight(1f).alignByBaseline())
                                }
                            }
                        }
                    }

                    if(res.citations.isNotEmpty()){
                        Rule(true)
                        Text("出处 · ${res.citations.size} 段",style=Paper.caption,color=Paper.muted)
                        Column(Modifier.fillMaxWidth()){
                            res.citations.forEachIndexed{idx,cit->
                                if(idx>0)Rule()
                                val open=idx in expandedIdx
                                Column(Modifier.fillMaxWidth().clickable{
                                    expandedIdx=if(open)expandedIdx-idx else expandedIdx+idx
                                }.padding(vertical=10.dp)){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Text(cit.source.substringBefore("（").removeSuffix(".pdf").removeSuffix(".epub"),
                                            style=Paper.label,color=Paper.ink,modifier=Modifier.weight(1f),
                                            maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if(open)"收起 ▴" else "${cit.locator} ▾",style=Paper.micro,color=Paper.brass)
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
                        Rule()
                        Text("继续追问",style=Paper.caption,color=Paper.muted)
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            res.followups.forEach{f->
                                OutlineAction(f){ submit(f) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
