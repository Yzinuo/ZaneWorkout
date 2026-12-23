package com.zane.workout.featuresettings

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
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Profile(t:Training,d:Diary,onSync:(suspend ()->String)?=null){
    val today=LocalDate.parse(d.date)
    val currentMonth=YearMonth.from(today)
    var month by rememberSaveable{mutableStateOf(currentMonth.toString())}
    val ym=YearMonth.parse(month)
    val canNext=ym<currentMonth
    var date by rememberSaveable{mutableStateOf(d.date)}
    var sex by remember{mutableStateOf(t.book.sex)}
    var theme by remember{mutableStateOf(t.book.theme)}
    val day=d.days[date]
    val monthly=d.history.filter{it.date.startsWith(month)&&it.count>0}
    fun switchMonth(targetYm:YearMonth){
        val prefix=targetYm.toString()
        month=prefix
        date=d.history.firstOrNull{it.date.startsWith(prefix) && it.count>0}?.date
            ?: if(targetYm==currentMonth) d.date else targetYm.atDay(1).toString()
    }
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember{mutableStateOf("")}
    var syncing by remember{mutableStateOf(false)}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)scope.launch{
            status="正在导出…"
            status=try{
                withContext(Dispatchers.IO){
                    context.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(d.export(t.book))}
                }
                "已导出训练记录与个人口令"
            }catch(e:java.io.IOException){"未能写入，请重新选择位置"}
            catch(e:SecurityException){"没有写入权限，请重新选择位置"}
        }
    }
    val importJson=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            status="正在导入…"
            status=try{
                val raw=withContext(Dispatchers.IO){
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
                }
                val count=t.importDiaryJson(raw)
                "已导入 $count 天训练记录"
            }catch(e:Exception){"导入失败，请确认选择的是本应用导出的 JSON 文件"}
        }
    }
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().background(Paper.canvas).padding(start=Paper.gutter,end=Paper.gutter,top=12.dp,bottom=8.dp),
            verticalAlignment=Alignment.CenterVertically){
            Text("我的",style=Paper.display,modifier=Modifier.weight(1f))
            Box(Modifier.size(44.dp).clickable{switchMonth(ym.minusMonths(1))}
                .semantics{contentDescription="上月"},contentAlignment=Alignment.Center){
                Text("‹",style=Paper.title,color=Paper.ink)
            }
            Text(month,style=Paper.number.copy(fontSize=14.sp),color=Paper.ink)
            Box(Modifier.size(44.dp).clickable(enabled=canNext){switchMonth(ym.plusMonths(1))}
                .semantics{contentDescription="下月"},contentAlignment=Alignment.Center){
                Text("›",style=Paper.title,color=if(canNext)Paper.ink else Paper.tick)
            }
        }
        Box(Modifier.padding(horizontal=Paper.gutter)){Rule(true)}
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter)){
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween){
            Row(Modifier.alignByBaseline()){
                Text("${monthly.size}",style=Paper.heroStat.copy(fontSize=28.sp,lineHeight=32.sp),color=Paper.ink,
                    modifier=Modifier.alignByBaseline())
                Text(" 天",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted,modifier=Modifier.alignByBaseline())
            }
            Row(Modifier.alignByBaseline()){
                Text(kgText(monthly.sumOf{it.volume}),style=Paper.heroStat.copy(fontSize=28.sp,lineHeight=32.sp),
                    color=Paper.positive,modifier=Modifier.alignByBaseline())
                Text(" kg",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
            }
        }
        val offset=ym.atDay(1).dayOfWeek.value-1
        val peak=monthly.maxOfOrNull{it.volume}?.coerceAtLeast(1)?:1L
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val width=maxOf(maxWidth,316.dp)
            Row(Modifier.horizontalScroll(rememberScrollState())){
                Column(Modifier.width(width)){
                    Row(Modifier.padding(bottom=4.dp)) { "一二三四五六日".forEach{ch->Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                        Text(ch.toString(),style=Paper.caption,color=Paper.muted)}} }
                    repeat((offset+ym.lengthOfMonth()+6)/7){w->
                        Row{
                            repeat(7){i->
                                val n=w*7+i-offset+1
                                if(n !in 1..ym.lengthOfMonth())Spacer(Modifier.weight(1f))
                                else {
                                    val iso=ym.atDay(n).toString()
                                    val active=iso==date
                                    val record=d.days[iso]
                                    Box(Modifier.weight(1f).height(46.dp).clickable{date=iso}
                                        .semantics{contentDescription=iso;selected=active},contentAlignment=Alignment.Center){
                                        Box(Modifier.size(34.dp).background(if(active)Paper.action else Color.Transparent,Paper.corner),
                                            contentAlignment=Alignment.Center){
                                            Text(n.toString(),style=Paper.number.copy(fontSize=14.sp),
                                                color=if(active)Paper.onAction else if(iso==d.date)Paper.positive else Paper.ink)
                                            if(active && record!=null && record.count>0)Box(Modifier.align(Alignment.BottomCenter)
                                                .padding(bottom=3.dp).fillMaxWidth(.45f).height(2.dp).background(Paper.onAction))
                                        }
                                        if(!active && record!=null && record.count>0)Box(Modifier.align(Alignment.BottomCenter)
                                            .fillMaxWidth(.16f+.62f*record.volume/peak).height(2.5.dp).background(Paper.positive))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp));Rule()
        Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
            val dayLabel=if(date==d.date)"今日" else date.removePrefix("$month-")
            Text(dayLabel + if(day!=null && day.lifts.isNotEmpty()) " · ${day.title}" else "",
                style=Paper.title,modifier=Modifier.weight(1f))
            if(date!=d.date){
                QuietAction("回到今天",color=Paper.ink,align=Alignment.CenterEnd){
                    date=d.date;month=currentMonth.toString()
                }
            } else if(day!=null && day.lifts.isNotEmpty() && monthly.size>1){
                Text(kgText(day.volume)+" kg",style=Paper.micro,color=Paper.positive)
            }
        }
        if(day==null || day.lifts.isEmpty()){
            Text("无训练记录",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted,
                modifier=Modifier.padding(bottom=6.dp))
        } else {
            val completedLifts=day.lifts.filter{it.completed>0}
            val pendingLifts=day.lifts.filter{it.completed==0}
            completedLifts.forEach{lift->
                val lines=lift.sets.filter{it.done}
                val sameLoad=lines.isNotEmpty() && lines.all{it.kg==lines[0].kg && it.reps==lines[0].reps}
                val liftVol=lift.sets.sumOf(SetLine::grams)
                Row(Modifier.fillMaxWidth().padding(top=10.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(6.dp).background(Paper.positive))
                    Spacer(Modifier.width(8.dp))
                    Text(t.exercises.getValue(lift.fig).zh,style=Paper.label,modifier=Modifier.weight(1f))
                    if(sameLoad){
                        Text("${lines.size} × ${lines[0].kg} × ${lines[0].reps}",style=Paper.micro,color=Paper.muted)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text("${kgText(liftVol)} kg",style=Paper.number.copy(fontSize=13.sp),color=Paper.ink)
                }
                if(!sameLoad){
                    FlowRow(Modifier.padding(start=14.dp,top=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        lines.forEach{s->
                            Text("${s.kg}×${s.reps}",style=Paper.number.copy(fontSize=12.sp),color=Paper.ink,
                                modifier=Modifier.background(Paper.inset,Paper.corner).padding(horizontal=8.dp,vertical=4.dp))
                        }
                    }
                }
            }
            if(pendingLifts.isNotEmpty()){
                Row(Modifier.fillMaxWidth().padding(top=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(6.dp).border(1.dp,Paper.tick))
                    Spacer(Modifier.width(8.dp))
                    Text(pendingLifts.joinToString(" / "){t.exercises.getValue(it.fig).zh},
                        style=Paper.caption,color=Paper.muted)
                }
            }
        }
        Spacer(Modifier.height(24.dp));Rule(true)
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
            Text("外观主题",style=Paper.label,modifier=Modifier.weight(1f))
            Row(Modifier.clip(Paper.corner).border(1.dp,Paper.strong,Paper.corner)){
                listOf("paper" to "羊皮纸","nocturne" to "暗夜").forEachIndexed { idx,(k,label)->
                    if(idx==1)Box(Modifier.width(1.dp).height(44.dp).background(Paper.strong))
                    val active=theme==k
                    Box(Modifier.height(44.dp).widthIn(min=64.dp)
                        .background(if(active)Paper.action else Paper.elevated)
                        .clickable{theme=k;t.book.theme=k;Paper.useDark(k=="nocturne")}
                        .padding(horizontal=12.dp),contentAlignment=Alignment.Center){
                        Text(label,style=Paper.caption.copy(fontSize=13.sp),
                            color=if(active)Paper.onAction else Paper.ink)
                    }
                }
            }
        }
        Rule()
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
            Text("解剖模型",style=Paper.label,modifier=Modifier.weight(1f))
            Row(Modifier.clip(Paper.corner).border(1.dp,Paper.strong,Paper.corner)){
                listOf("Male" to "男","Female" to "女").forEachIndexed { idx,(s,label)->
                    if(idx==1)Box(Modifier.width(1.dp).height(44.dp).background(Paper.strong))
                    Box(Modifier.width(52.dp).height(44.dp)
                        .background(if(sex==s)Paper.action else Paper.elevated)
                        .clickable{sex=s;t.book.sex=s},contentAlignment=Alignment.Center){
                        Text(label,style=Paper.caption.copy(fontSize=13.sp),
                            color=if(sex==s)Paper.onAction else Paper.ink)
                    }
                }
            }
        }
        Rule()
        val coach=LocalCoach.current
        Row(Modifier.fillMaxWidth().heightIn(min=54.dp).clickable{coach("settings")},verticalAlignment=Alignment.CenterVertically){
            Text("AI 纠偏服务",style=Paper.label,modifier=Modifier.weight(1f))
            Text("配置 ›",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
        }
        if(onSync!=null){
            Rule()
            Row(Modifier.fillMaxWidth().heightIn(min=54.dp).clickable(enabled=!syncing){
                syncing=true
                status="正在同步云端记录…"
                scope.launch {
                    status=try{ onSync() } finally { syncing=false }
                }
            },verticalAlignment=Alignment.CenterVertically){
                Text("云端同步",style=Paper.label,modifier=Modifier.weight(1f))
                Text(if(syncing)"同步中…" else "立即同步 ›",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
            }
        }
        Rule()
        Row(Modifier.fillMaxWidth().heightIn(min=54.dp),verticalAlignment=Alignment.CenterVertically){
            Text("本地备份",style=Paper.label,modifier=Modifier.weight(1f))
            QuietAction("导出",color=Paper.ink,align=Alignment.CenterEnd){export.launch("ZaneWorkOut-${d.date}.json")}
            Spacer(Modifier.width(14.dp))
            VerticalRule(16.dp)
            Spacer(Modifier.width(14.dp))
            QuietAction("导入",color=Paper.ink,align=Alignment.CenterEnd){importJson.launch(arrayOf("application/json","text/*"))}
        }
        if(status.isNotEmpty())Text(status,style=Paper.caption,color=Paper.positive,modifier=Modifier.padding(top=4.dp))
        Spacer(Modifier.height(48.dp))
        }
    }
}