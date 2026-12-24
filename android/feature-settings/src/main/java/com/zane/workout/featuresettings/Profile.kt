package com.zane.workout.featuresettings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth

@Composable fun Profile(
    t:Training,
    d:Diary,
    onSync:(suspend ()->String)?=null,
    onOpenExercise:(String)->Unit={},
    onGoToday:()->Unit={},
    hasApiKey:Boolean=false,
    resetKey:Int=0
){
    val today=LocalDate.parse(d.date)
    val currentMonth=YearMonth.from(today)
    var month by rememberSaveable{mutableStateOf(currentMonth.toString())}
    val ym=YearMonth.parse(month)
    val canNext=ym<currentMonth
    var date by rememberSaveable{mutableStateOf(d.date)}
    var detailDate by rememberSaveable{mutableStateOf<String?>(null)}
    var showSettings by rememberSaveable{mutableStateOf(false)}
    var regionFilter by rememberSaveable{mutableStateOf<String?>(null)}
    var showAllHistory by rememberSaveable{mutableStateOf(false)}
    var sectionMode by rememberSaveable{mutableIntStateOf(0)} // 0=训练记录 1=动作趋势
    var trendFig by rememberSaveable{mutableStateOf("")}
    var sex by remember{mutableStateOf(t.book.sex)}
    var theme by remember{mutableStateOf(t.book.theme)}
    val monthly=d.history.filter{it.date.startsWith(month)&&it.count>0}

    LaunchedEffect(resetKey){
        if(resetKey>0){detailDate=null;showSettings=false}
    }
    fun switchMonth(targetYm:YearMonth){
        val prefix=targetYm.toString()
        month=prefix
        regionFilter=null
        date=d.history.firstOrNull{it.date.startsWith(prefix) && it.count>0}?.date
            ?: if(targetYm==currentMonth) d.date else targetYm.atDay(1).toString()
    }
    if(detailDate!=null){
        val targetDate=detailDate!!
        DayLogDetail(
            t=t,
            d=d,
            date=targetDate,
            back={detailDate=null},
            onOpenExercise=onOpenExercise,
            onEditToday=if(targetDate==d.date){ {detailDate=null;onGoToday()} } else null
        )
        return
    }
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember{mutableStateOf("")}
    var statusError by remember{mutableStateOf(false)}
    var syncing by remember{mutableStateOf(false)}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)scope.launch{
            status="正在导出…";statusError=false
            try{
                withContext(Dispatchers.IO){
                    context.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(d.export(t.book))}
                }
                status="已导出训练记录与个人口令";statusError=false
            }catch(_:java.io.IOException){status="未能写入，请重新选择位置";statusError=true}
            catch(_:SecurityException){status="没有写入权限，请重新选择位置";statusError=true}
        }
    }
    val importJson=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            status="正在导入…";statusError=false
            try{
                val raw=withContext(Dispatchers.IO){
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
                }
                val count=t.importDiaryJson(raw)
                sex=t.book.sex
                status="已导入 $count 天训练记录";statusError=false
            }catch(_:Exception){status="导入失败，请确认选择的是本应用导出的 JSON 文件";statusError=true}
        }
    }
    if(showSettings){
        BackHandler{showSettings=false}
        val coach=LocalCoach.current
        Column(Modifier.fillMaxSize().background(Paper.canvas)){
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),
                verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.heightIn(min=48.dp).clickable{showSettings=false}.padding(end=16.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Canvas(Modifier.size(8.dp,12.dp)){
                        val sw=1.5.dp.toPx()
                        drawLine(Paper.ink,Offset(size.width*.8f,0f),Offset(size.width*.15f,center.y),sw,StrokeCap.Round)
                        drawLine(Paper.ink,Offset(size.width*.15f,center.y),Offset(size.width*.8f,size.height),sw,StrokeCap.Round)
                    }
                    Spacer(Modifier.width(5.dp))
                    Text("返回",style=Paper.label.copy(fontSize=13.sp),color=Paper.ink)
                }
                Text("设置",style=Paper.title,modifier=Modifier.weight(1f))
            }
            Rule(true)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=Paper.gutter)){
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically){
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
                Row(Modifier.fillMaxWidth().heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically){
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
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable{coach("settings")},verticalAlignment=Alignment.CenterVertically){
                    Text("AI 与云端服务",style=Paper.label,modifier=Modifier.weight(1f))
                    Text(if(hasApiKey)"已填 Key ›" else "未填 Key ›",
                        style=Paper.caption.copy(fontSize=13.sp),
                        color=if(hasApiKey)Paper.positive else Paper.muted)
                }
                if(onSync!=null){
                    Rule()
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(enabled=!syncing){
                        syncing=true;status="正在同步云端记录…";statusError=false
                        scope.launch {
                            val res=try{ onSync() } finally { syncing=false }
                            status=res
                            statusError=res.startsWith("请先") || res.startsWith("未能")
                        }
                    },verticalAlignment=Alignment.CenterVertically){
                        Text("云端同步",style=Paper.label,modifier=Modifier.weight(1f))
                        Text(if(syncing)"同步中…" else "立即同步 ›",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
                    }
                }
                Rule()
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("本地备份",style=Paper.label,modifier=Modifier.weight(1f))
                    QuietAction("导出",color=Paper.ink,align=Alignment.CenterEnd){export.launch("ZaneWorkOut-${d.date}.json")}
                    Spacer(Modifier.width(14.dp))
                    VerticalRule(16.dp,strong=true)
                    Spacer(Modifier.width(14.dp))
                    QuietAction("导入",color=Paper.ink,align=Alignment.CenterEnd){importJson.launch(arrayOf("*/*"))}
                }
                if(status.isNotEmpty()){
                    Text(status,style=Paper.caption.copy(fontSize=13.sp),
                        color=if(statusError)Paper.warning else Paper.positive,
                        modifier=Modifier.padding(top=6.dp))
                }
                Spacer(Modifier.height(36.dp))
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().background(Paper.canvas).padding(start=Paper.gutter,end=12.dp,top=10.dp,bottom=6.dp),
            verticalAlignment=Alignment.CenterVertically){
            Text("我的",style=Paper.display,modifier=Modifier.weight(1f))
            Box(Modifier.size(40.dp).clickable{switchMonth(ym.minusMonths(1))}
                .semantics{contentDescription="上月"},contentAlignment=Alignment.Center){
                Text("‹",style=Paper.title,color=Paper.ink)
            }
            Text(month,style=Paper.number.copy(fontSize=13.5.sp),color=Paper.ink)
            Box(Modifier.size(40.dp).clickable(enabled=canNext){switchMonth(ym.plusMonths(1))}
                .semantics{contentDescription="下月"},contentAlignment=Alignment.Center){
                Text("›",style=Paper.title,color=if(canNext)Paper.ink else Paper.tick)
            }
            Spacer(Modifier.width(2.dp))
            OutlineAction("设置"){showSettings=true}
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
                    val mVol=monthly.sumOf{it.volume}
                    Text(kgText(mVol),style=Paper.heroStat.copy(fontSize=28.sp,lineHeight=32.sp),
                        color=if(mVol>0L)Paper.positive else Paper.ink,modifier=Modifier.alignByBaseline())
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
                                        val hasLifts=record!=null && record.lifts.isNotEmpty()
                                        val hasDone=record!=null && record.count>0
                                        val matchesFilter=remember(record,regionFilter,t.exercises){
                                            regionFilter==null || (hasLifts && record!!.regionBreakdown(t.exercises).any{it.region==regionFilter})
                                        }
                                        val regionTag=remember(record,t.exercises){
                                            if(hasLifts)record!!.regionCalendarLabel(t.exercises) else ""
                                        }
                                        Box(Modifier.weight(1f).height(52.dp)
                                            .alpha(if(regionFilter!=null && !matchesFilter)0.24f else 1f)
                                            .clickable{date=iso}
                                            .semantics{contentDescription=iso;selected=active},contentAlignment=Alignment.Center){
                                            Box(Modifier.widthIn(min=36.dp).fillMaxWidth(.88f).height(44.dp)
                                                .background(if(active)Paper.action else if(hasDone)Paper.tint.copy(alpha=0.65f) else Color.Transparent,Paper.corner)
                                                .padding(vertical=3.dp),
                                                contentAlignment=Alignment.Center){
                                                Column(horizontalAlignment=Alignment.CenterHorizontally){
                                                    Text(n.toString(),style=Paper.number.copy(fontSize=13.sp,lineHeight=15.sp),
                                                        color=if(active)Paper.onAction else if(iso==d.date)Paper.positive else Paper.ink)
                                                    if(regionTag.isNotEmpty()){
                                                        Text(regionTag,
                                                            style=Paper.caption.copy(fontSize=9.sp,lineHeight=11.sp,
                                                                fontWeight=if(hasDone)FontWeight.SemiBold else FontWeight.Normal),
                                                            color=if(active)Paper.onAction else if(hasDone)Paper.positive else Paper.muted,
                                                            maxLines=1,softWrap=false,overflow=TextOverflow.Clip)
                                                    }
                                                }
                                                if(active && hasDone)Box(Modifier.align(Alignment.BottomCenter)
                                                    .padding(bottom=3.dp).fillMaxWidth(.45f).height(2.dp).background(Paper.onAction))
                                            }
                                            if(!active && hasDone)Box(Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth(.16f+.62f*record!!.volume/peak).height(2.5.dp).background(Paper.positive))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Unified 1-line summary bar directly underneath calendar
            val selectedRecord=d.days[date]
            Spacer(Modifier.height(6.dp))
            Rule()
            if(selectedRecord!=null && selectedRecord.lifts.isNotEmpty()){
                val pDate=runCatching{LocalDate.parse(date)}.getOrNull()
                val shortDate=if(pDate!=null)"${pDate.monthValue}/${pDate.dayOfMonth} 周"+"一二三四五六日"[pDate.dayOfWeek.value-1] else date
                val label=selectedRecord.regionCalendarLabel(t.exercises)
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                    .clickable{detailDate=date}
                    .padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(shortDate,style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                    if(label.isNotEmpty()){
                        Text(" · $label · ",style=Paper.caption,color=Paper.positive)
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("${kgText(selectedRecord.volume)} kg",style=Paper.number.copy(fontSize=13.sp),
                        color=Paper.muted,modifier=Modifier.weight(1f))
                    Text("明细 ›",style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(date==d.date)"今日暂无记录" else "$date · 无记录",
                        style=Paper.caption,color=Paper.muted,modifier=Modifier.weight(1f))
                    if(date!=d.date){
                        QuietAction("回到今天",color=Paper.ink,align=Alignment.CenterEnd){
                            switchMonth(currentMonth);date=d.date
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp));Rule(true)
            // 7-day rolling muscle load & recovery map (zero prose!)
            val load7=remember(d.history,d.date,t.exercises){d.rolling7DayLoad(t.exercises)}
            val loadDone=remember(load7){load7.filter{it.workingSets7d>=10}.map{it.region}.toSet()}
            val loadActive=remember(load7){load7.filter{it.workingSets7d in 1..9}.map{it.region}.toSet()}
            if(load7.isNotEmpty()){
                Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                    VesaliusBodyMap(
                        planned=emptySet(),
                        active=loadActive,
                        done=loadDone,
                        modifier=Modifier.height(86.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        load7.chunked(2).forEach{pair->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(18.dp)){
                                pair.forEach{item->
                                    val agoLabel=when(item.daysSinceLast){
                                        null->"未练"
                                        0->"今天"
                                        1->"昨天"
                                        else->"${item.daysSinceLast}天前"
                                    }
                                    val col=when{
                                        item.workingSets7d>=10 -> Paper.positive
                                        item.workingSets7d>0 -> Paper.prime
                                        else -> Paper.muted.copy(alpha=0.6f)
                                    }
                                    Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically){
                                        Box(Modifier.size(5.dp).background(col))
                                        Spacer(Modifier.width(5.dp))
                                        Text(item.region,style=Paper.caption.copy(fontSize=11.5.sp),color=Paper.ink)
                                        Spacer(Modifier.weight(1f))
                                        Text("${item.workingSets7d}组·$agoLabel",
                                            style=Paper.micro.copy(fontSize=9.5.sp,letterSpacing=0.01.em),
                                            color=if(item.workingSets7d>0)Paper.ink else Paper.muted,
                                            maxLines=1)
                                    }
                                }
                                if(pair.size==1){
                                    Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd){
                                        Text("近 7 日累计",style=Paper.micro.copy(fontSize=10.sp),color=Paper.muted)
                                    }
                                }
                            }
                        }
                    }
                }
                Rule(true)
            }
            // 2-mode bottom ledger switch: 训练记录 | 动作趋势
            Row(Modifier.fillMaxWidth().padding(top=6.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(16.dp)){
                    listOf("训练记录","动作趋势").forEachIndexed{idx,title->
                        val active=sectionMode==idx
                        Text(title,
                            style=Paper.title.copy(fontSize=19.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium),
                            color=if(active)Paper.ink else Paper.tick,
                            modifier=Modifier.clickable{sectionMode=idx}.padding(vertical=6.dp))
                    }
                }
                if(sectionMode==0){
                    Row(Modifier.clip(Paper.corner).border(1.dp,Paper.strong,Paper.corner)){
                        listOf(false to "本月", true to "全部").forEachIndexed{i,(isAll,label)->
                            if(i==1)Box(Modifier.width(1.dp).height(32.dp).background(Paper.strong))
                            val sel=showAllHistory==isAll
                            Box(Modifier.height(32.dp).background(if(sel)Paper.action else Paper.elevated)
                                .clickable{
                                    showAllHistory=isAll
                                    if(!isAll)regionFilter=null
                                }.padding(horizontal=11.dp),contentAlignment=Alignment.Center){
                                Text(label,style=Paper.caption.copy(fontSize=12.sp,fontWeight=if(sel)FontWeight.SemiBold else FontWeight.Normal),
                                    color=if(sel)Paper.onAction else Paper.muted)
                            }
                        }
                    }
                }
            }
            if(sectionMode==1){
                val loggedFigs=remember(d.history){
                    d.history.flatMap{it.lifts}.filter{it.completed>0}
                        .groupBy{it.fig}.entries.sortedByDescending{it.value.size}.map{it.key}
                }
                if(loggedFigs.isEmpty()){
                    Column(Modifier.fillMaxWidth().padding(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text("完成一次训练后即可查看重量与估算 1RM 趋势",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
                        QuietAction("前往今日训练 ›",color=Paper.positive,onClick=onGoToday)
                    }
                } else {
                    val chosenFig=if(trendFig in loggedFigs)trendFig else loggedFigs.first()
                    val stats=remember(d.history,chosenFig){d.exerciseStats(chosenFig)}
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        loggedFigs.forEach{fig->
                            val ex=t.exercises[fig] ?: return@forEach
                            Chip(ex.zh,fig==chosenFig){trendFig=fig}
                        }
                    }
                    if(stats!=null){
                        val best1Rm=if(stats.best1RmKg>0.0) String.format(java.util.Locale.US,"%.1f",stats.best1RmKg) else ""
                        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(
                                buildString {
                                    append("最近 ${stats.lastBestLabel}")
                                    if(best1Rm.isNotEmpty()) append(" · 估 1RM $best1Rm kg")
                                    append(" · ${stats.sessions} 次")
                                },
                                style=Paper.number.copy(fontSize=12.5.sp),
                                color=Paper.ink,
                                modifier=Modifier.weight(1f)
                            )
                            QuietAction("3D ›",color=Paper.positive,align=Alignment.CenterEnd){onOpenExercise(chosenFig)}
                        }
                        TrendChart(stats.points)
                    }
                }
            } else {
            val scopeSessions=remember(d.history,month,showAllHistory){
                if(showAllHistory)d.history.filter{it.lifts.isNotEmpty()}
                else d.history.filter{it.date.startsWith(month) && it.lifts.isNotEmpty()}
            }
            val regionStats=remember(scopeSessions,t.exercises){
                scopeSessions.monthlyRegionStats(t.exercises)
            }
            if(regionStats.isNotEmpty()){
                val maxSets=regionStats.maxOf{it.completedSets}.coerceAtLeast(1)
                Column(Modifier.padding(vertical=6.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    regionStats.forEach{stat->
                        val selected=regionFilter==stat.region
                        Column(
                            Modifier.fillMaxWidth().clip(Paper.corner)
                                .background(if(selected)Paper.tint else Color.Transparent)
                                .clickable{regionFilter=if(selected)null else stat.region}
                                .padding(horizontal=if(selected)8.dp else 0.dp,vertical=6.dp)
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(stat.region,
                                    style=Paper.label.copy(fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal),
                                    color=if(selected)Paper.positive else Paper.ink,
                                    modifier=Modifier.weight(1f))
                                Text("${stat.sessions}天 · ${stat.completedSets}组 · ${kgText(stat.volumeGrams)} kg",
                                    style=Paper.number.copy(fontSize=12.sp),
                                    color=if(selected)Paper.positive else Paper.muted)
                            }
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.fillMaxWidth().height(3.dp).background(Paper.rule)){
                                Box(Modifier.fillMaxWidth((stat.completedSets.toFloat()/maxSets).coerceIn(0.06f,1f))
                                    .fillMaxHeight().background(Paper.positive))
                            }
                        }
                    }
                }
                if(regionFilter!=null){
                    Row(Modifier.fillMaxWidth().padding(bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(
                            "仅看 $regionFilter ×",
                            style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),
                            color=Paper.positive,
                            modifier=Modifier.clip(Paper.corner).background(Paper.tint)
                                .clickable{regionFilter=null}.padding(horizontal=10.dp,vertical=5.dp)
                        )
                    }
                }
            }
            val filteredSessions=remember(scopeSessions,regionFilter,t.exercises){
                if(regionFilter==null)scopeSessions
                else scopeSessions.filter{sess->sess.regionBreakdown(t.exercises).any{it.region==regionFilter}}
            }
            if(filteredSessions.isEmpty()){
                Column(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    val emptyText=when{
                        regionFilter!=null && showAllHistory -> "暂无「$regionFilter」记录"
                        regionFilter!=null -> "本月无「$regionFilter」记录"
                        showAllHistory -> "暂无训练记录"
                        else -> "本月暂无训练记录"
                    }
                    Text(emptyText,style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
                    QuietAction("前往今日训练 ›",color=Paper.positive,onClick=onGoToday)
                }
            } else {
                filteredSessions.forEach{sess->
                    val parsed=runCatching{LocalDate.parse(sess.date)}.getOrNull()
                    val dateLabel=if(parsed!=null){
                        val week="周"+"一二三四五六日"[parsed.dayOfWeek.value-1]
                        if(parsed.year!=today.year)"${parsed.year}/${parsed.monthValue}/${parsed.dayOfMonth} $week"
                        else "${parsed.monthValue}/${parsed.dayOfMonth} $week"
                    } else sess.date
                    val regions=sess.regionBreakdown(t.exercises)
                    val regionLine=regions.joinToString(" · "){r->
                        if(sess.count>0 && r.completedSets>0)"${r.region} ${r.completedSets}" else r.region
                    }
                    Rule()
                    Column(
                        Modifier.fillMaxWidth().heightIn(min=60.dp)
                            .clickable{date=sess.date;detailDate=sess.date}
                            .padding(vertical=11.dp),
                        verticalArrangement=Arrangement.spacedBy(3.dp)
                    ){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(dateLabel,style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                            if(sess.date==d.date){
                                Spacer(Modifier.width(6.dp))
                                Text("今日",style=Paper.caption.copy(fontSize=10.5.sp,fontWeight=FontWeight.SemiBold),
                                    color=Paper.positive,
                                    modifier=Modifier.background(Paper.tint,Paper.corner).padding(horizontal=5.dp,vertical=1.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(sess.title.ifBlank{"自由训练"},style=Paper.caption,color=Paper.muted,
                                modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("${kgText(sess.volume)} kg",style=Paper.number.copy(fontSize=13.sp),
                                color=if(sess.count>0)Paper.ink else Paper.muted)
                            Text(" ›",style=Paper.title,color=Paper.tick)
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(regionLine,style=Paper.caption,color=if(sess.count>0)Paper.positive else Paper.muted,
                                modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("${sess.lifts.size} 项",style=Paper.micro,color=Paper.muted)
                        }
                    }
                }
            }
            }
            Spacer(Modifier.height(44.dp))
        }
    }
}

@Composable private fun TrendChart(points:List<ExercisePoint>){
    if(points.isEmpty())return
    val use1Rm=points.any{it.est1RmKg>0.0}
    val values=points.map{if(use1Rm)it.est1RmKg else it.bestReps.toDouble()}
    val rawMax=values.maxOrNull() ?: 1.0
    val rawMin=values.minOrNull() ?: 0.0
    val pad=(rawMax-rawMin).coerceAtLeast(if(use1Rm)5.0 else 2.0)*0.22
    val vMax=rawMax+pad
    val vMin=(rawMin-pad).coerceAtLeast(0.0)
    val span=(vMax-vMin).coerceAtLeast(1.0)
    val lineCol=Paper.positive
    val gridCol=Paper.rule
    val dotBg=Paper.canvas
    Column(Modifier.fillMaxWidth().padding(top=4.dp,bottom=12.dp)){
        Box(Modifier.fillMaxWidth().height(148.dp)){
            Canvas(Modifier.fillMaxSize().padding(horizontal=10.dp,vertical=14.dp)){
                for(f in listOf(0f,0.5f,1f)){
                    val y=size.height*f
                    drawLine(gridCol,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
                }
                val coords=values.mapIndexed{i,v->
                    val x=if(values.size==1) size.width*0.5f else size.width*i/(values.size-1)
                    val y=size.height*(1f-((v-vMin)/span).toFloat().coerceIn(0f,1f))
                    Offset(x,y)
                }
                if(coords.size>=2){
                    val path=Path().apply{
                        moveTo(coords.first().x,coords.first().y)
                        coords.drop(1).forEach{lineTo(it.x,it.y)}
                    }
                    drawPath(path,lineCol,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
                }
                coords.forEachIndexed{i,p->
                    drawCircle(dotBg,5.dp.toPx(),p)
                    drawCircle(lineCol,if(i==coords.lastIndex)4.5.dp.toPx() else 3.2.dp.toPx(),p,
                        style=if(i==coords.lastIndex) androidx.compose.ui.graphics.drawscope.Fill else androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
                }
            }
            val unit=if(use1Rm)"kg" else "次"
            Text(String.format(java.util.Locale.US,"%.0f %s",vMax,unit),
                style=Paper.micro.copy(fontSize=9.5.sp),color=Paper.tick,modifier=Modifier.align(Alignment.TopStart))
            Text(String.format(java.util.Locale.US,"%.0f %s",vMin,unit),
                style=Paper.micro.copy(fontSize=9.5.sp),color=Paper.tick,modifier=Modifier.align(Alignment.BottomStart))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.SpaceBetween){
            Text(points.first().date.takeLast(5),style=Paper.micro.copy(fontSize=10.sp),color=Paper.tick)
            if(points.size>1)Text(points.last().date.takeLast(5),style=Paper.micro.copy(fontSize=10.sp),color=Paper.muted)
        }
    }
}
