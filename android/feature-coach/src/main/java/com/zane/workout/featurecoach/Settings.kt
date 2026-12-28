package com.zane.workout.featurecoach

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.*

@Composable internal fun Field(value:String,hint:String,secret:Boolean=false,edit:(String)->Unit){
    BasicTextField(
        value,
        edit,
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Paper.inset)
            .heightIn(min=48.dp)
            .padding(horizontal=14.dp,vertical=13.dp),
        textStyle=Paper.label.copy(color=Paper.ink),
        cursorBrush=SolidColor(Paper.action),
        singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=if(secret) KeyboardType.Password else KeyboardType.Text),
        visualTransformation=if(secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){
            if(value.isEmpty()) Text(hint,style=Paper.label,color=Paper.muted)
            inner()
        }}
    )
}

@Composable internal fun TopBar(title:String,subtitle:String="",back:()->Unit){
    Row(
        Modifier.fillMaxWidth().background(Paper.canvas).padding(horizontal=14.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically
    ){
        Row(
            Modifier.heightIn(min=40.dp)
                .then(
                    if(!Paper.dark) Modifier.shadow(
                        elevation=6.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    ) else Modifier
                )
                .clip(Paper.pill)
                .background(Paper.elevated)
                .clickable(onClick=back)
                .padding(horizontal=13.dp,vertical=9.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Canvas(Modifier.size(8.dp,12.dp)){
                val sw=1.8.dp.toPx()
                drawLine(Paper.ink,Offset(size.width*.8f,0f),Offset(size.width*.15f,center.y),sw,StrokeCap.Round)
                drawLine(Paper.ink,Offset(size.width*.15f,center.y),Offset(size.width*.8f,size.height),sw,StrokeCap.Round)
            }
            Spacer(Modifier.width(6.dp))
            Text("返回",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)){
            Text(title,style=Paper.title.copy(fontSize=18.sp),maxLines=1)
            if(subtitle.isNotEmpty()){
                Text(subtitle,style=Paper.caption.copy(fontSize=12.sp),color=Paper.muted,maxLines=1)
            }
        }
    }
}

@Composable fun CoachSettings(back:()->Unit) {
    val ctx=LocalContext.current
    val clipboard=LocalClipboardManager.current
    val scope=rememberCoroutineScope()
    var c by remember{mutableStateOf(Config.read(ctx))}
    var status by remember{mutableStateOf("")}
    var statusWarn by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var showKey by remember{mutableStateOf(false)}
    var showAdvanced by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxSize().background(Paper.canvas).imePadding()) {
        TopBar("AI 与云端服务",back=back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)
        ){
            StudioCard(modifier=Modifier.fillMaxWidth()){
                Text("DeepSeek API Key",style=Paper.subtitle)
                Spacer(Modifier.height(10.dp))
                Field(c.key,"sk-...",secret=!showKey){c=c.copy(key=it);status="";statusWarn=false}
                Row(Modifier.fillMaxWidth().padding(top=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("仅本次会话",style=Paper.caption,color=Paper.tertiary,modifier=Modifier.weight(1f))
                    QuietAction("粘贴",color=Paper.ink,align=Alignment.CenterEnd){
                        clipboard.getText()?.text?.trim()?.takeIf{it.isNotEmpty()}?.let{
                            c=c.copy(key=it);status="";statusWarn=false
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    QuietAction(if(showKey)"隐藏" else "显示",color=Paper.muted,align=Alignment.CenterEnd){
                        showKey=!showKey
                    }
                    if(c.key.isNotEmpty()){
                        Spacer(Modifier.width(14.dp))
                        QuietAction("清除",color=Paper.muted,align=Alignment.CenterEnd){
                            c=c.copy(key="")
                            status=""
                            statusWarn=false
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("后端已配置密钥时请留空。手填密钥会发送给所选后端，仅支持 HTTPS 或本机回环地址。",style=Paper.caption,color=Paper.muted)
            }

            PrimaryAction(if(busy)"检测中…" else "保存并测试连接",Modifier.fillMaxWidth(),enabled=!busy){
                if(!busy){
                    val settings=Config(
                        c.base.trim().trimEnd('/').ifBlank{Config.DEFAULT_CLOUD_URL},
                        c.model.trim(),
                        c.token.trim().ifBlank{Config.DEFAULT_SERVICE_TOKEN},
                        c.key.trim()
                    )
                    if(runCatching{settings.save(ctx)}.isFailure){
                        status="地址或密钥格式无效，请检查后重试"
                        statusWarn=true
                    } else {
                        c=settings
                        busy=true
                        statusWarn=false
                        scope.launch {
                            status=try {
                                val r=settings.call("/health").first
                                val books=r.getInt("books")
                                val chunks=r.getInt("chunks")
                                if(settings.key.isNotBlank()){
                                    val (valid,code)=settings.verifyKey()
                                    if(valid){
                                        statusWarn=false
                                        "已连接 · $books 本 · $chunks 段 · DeepSeek Key 可用"
                                    } else if(code==401){
                                        statusWarn=true
                                        "已连接书库，但 DeepSeek API Key 无效（请检查密钥）"
                                    } else {
                                        statusWarn=true
                                        "已连接书库 · DeepSeek 校验失败（HTTP $code）"
                                    }
                                } else {
                                    statusWarn=false
                                    if(r.optBoolean("model_configured")) "已连接 · $books 本 · $chunks 段 · 后端已配置模型"
                                    else "已连接 · $books 本 · $chunks 段 · 教材检索"
                                }
                            } catch(_:SecurityException){
                                statusWarn=true
                                "已保存 · 服务令牌不匹配，请展开高级配置核对"
                            } catch(_:Exception){
                                statusWarn=true
                                "已保存 · 暂未连接云端书库，可先使用离线速查"
                            }
                            busy=false
                        }
                    }
                }
            }

            if(status.isNotEmpty()){
                Text(status,style=Paper.caption.copy(fontSize=13.sp),color=if(statusWarn) Paper.warning else Paper.positive,modifier=Modifier.padding(horizontal=4.dp))
            }

            StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                Row(
                    Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{showAdvanced=!showAdvanced},
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Text("高级服务器配置",style=Paper.subtitle.copy(fontSize=15.sp),color=Paper.ink,modifier=Modifier.weight(1f))
                    Text(if(showAdvanced)"收起" else "展开 ›",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.muted)
                }
                if(showAdvanced){
                    Column(Modifier.padding(top=10.dp,bottom=6.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("后端服务地址",style=Paper.caption,color=Paper.muted)
                            Field(c.base,Config.DEFAULT_CLOUD_URL){c=c.copy(base=it);status="";statusWarn=false}
                        }
                        Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("模型名称",style=Paper.caption,color=Paper.muted)
                            Field(c.model,"deepseek-flash"){c=c.copy(model=it);status="";statusWarn=false}
                        }
                        Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("服务令牌",style=Paper.caption,color=Paper.muted)
                            Field(c.token,"已随安装包预设 · X-Service-Token",secret=true){c=c.copy(token=it);status="";statusWarn=false}
                        }
                        QuietAction("恢复默认预设",color=Paper.positive){
                            c=c.copy(base=Config.DEFAULT_CLOUD_URL,token=Config.DEFAULT_SERVICE_TOKEN,model="")
                            status="已恢复默认服务器预设，请点击上方按钮保存"
                            statusWarn=false
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
