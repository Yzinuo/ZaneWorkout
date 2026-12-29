package com.zane.workout.featuresettings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class TrendHeadline(
    val caption:String,
    val valueText:String,
    val curveHint:String="",
    val isScrubbing:Boolean=false
)

internal object TrendScrubber {
    fun indexForFraction(fraction:Float, count:Int):Int? {
        if(count<=0) return null
        if(count==1) return 0
        return (fraction.coerceIn(0f,1f)*(count-1)).roundToInt().coerceIn(0,count-1)
    }

    private fun fmtFloat(value:Float, decimals:Int):String {
        val raw=if(decimals<=0) value.roundToInt().toString()
            else String.format(Locale.US,"%.${decimals}f",value)
        return if(decimals>0) raw.trimEnd('0').trimEnd('.') else raw
    }

    fun headlineForVolume(
        periodLabel:String,
        totalKgText:String,
        points:List<Pair<String,Float>>,
        scrubIndex:Int?
    ):TrendHeadline {
        val pt=scrubIndex?.let{points.getOrNull(it)}
        return if(pt!=null) TrendHeadline(
            caption="${pt.first} · 单次容量",
            valueText=fmtFloat(pt.second,1),
            curveHint="单次容量走势",
            isScrubbing=true
        ) else TrendHeadline(
            caption=periodLabel,
            valueText=totalKgText,
            curveHint="单次容量走势",
            isScrubbing=false
        )
    }

    fun headlineForSets(
        periodLabel:String,
        totalSetsText:String,
        points:List<Pair<String,Float>>,
        scrubIndex:Int?
    ):TrendHeadline {
        val pt=scrubIndex?.let{points.getOrNull(it)}
        return if(pt!=null) TrendHeadline(
            caption="${pt.first} · 单次组数",
            valueText=pt.second.roundToInt().toString(),
            curveHint="单次组数走势",
            isScrubbing=true
        ) else TrendHeadline(
            caption=periodLabel,
            valueText=totalSetsText,
            curveHint="单次组数走势",
            isScrubbing=false
        )
    }

    fun headlineForExercise(
        exerciseName:String,
        use1Rm:Boolean,
        defaultValue:String,
        points:List<Pair<String,Float>>,
        scrubIndex:Int?
    ):TrendHeadline {
        val metric=if(use1Rm)"估算 1RM" else "最佳次数"
        val pt=scrubIndex?.let{points.getOrNull(it)}
        return if(pt!=null) TrendHeadline(
            caption="${pt.first} · $metric",
            valueText=if(use1Rm) String.format(Locale.US,"%.1f",pt.second) else pt.second.roundToInt().toString(),
            curveHint="",
            isScrubbing=true
        ) else TrendHeadline(
            caption="$exerciseName · $metric",
            valueText=defaultValue,
            curveHint="",
            isScrubbing=false
        )
    }
}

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
    var profileTab by rememberSaveable{mutableIntStateOf(0)} // 0=数据趋势 1=日历记录
    var period by rememberSaveable{mutableStateOf("1M")}
    var trendFig by rememberSaveable{mutableStateOf("")} // "" = 正式组数
    var month by rememberSaveable{mutableStateOf(currentMonth.toString())}
    val ym=YearMonth.parse(month)
    val canNext=ym<currentMonth
    var date by rememberSaveable{mutableStateOf(d.date)}
    var detailDate by rememberSaveable{mutableStateOf<String?>(null)}
    var showSettings by rememberSaveable{mutableStateOf(false)}
    var regionFilter by rememberSaveable{mutableStateOf<String?>(null)}
    var showAllHistory by rememberSaveable{mutableStateOf(false)}
    var sex by remember{mutableStateOf(t.book.sex)}
    var theme by remember{mutableStateOf(t.book.theme)}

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
            Row(
                Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),
                verticalAlignment=Alignment.CenterVertically
            ){
                BackButton(onClick={showSettings=false})
                Spacer(Modifier.width(8.dp))
                Text("设置",style=Paper.display.copy(fontSize=22.sp),modifier=Modifier.weight(1f))
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal=Paper.gutter,vertical=10.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)
            ){
                SectionEyebrow("偏好设置")
                StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp)){
                    Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("外观主题",style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                        SegmentedPill(
                            options=listOf("奶油","暗夜"),
                            selectedIndex=if(theme=="nocturne") 1 else 0,
                            onSelect={idx->
                                val next=if(idx==1)"nocturne" else "paper"
                                theme=next;t.book.theme=next;Paper.useDark(next=="nocturne")
                            },
                            compact=true
                        )
                    }
                    Rule()
                    Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("解剖模型",style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                        SegmentedPill(
                            options=listOf("男","女"),
                            selectedIndex=if(sex=="Female") 1 else 0,
                            onSelect={idx->
                                val next=if(idx==1)"Female" else "Male"
                                sex=next;t.book.sex=next
                            },
                            compact=true
                        )
                    }
                }

                SectionEyebrow("服务与数据",modifier=Modifier.padding(top=4.dp))
                StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=6.dp)){
                    Row(
                        Modifier.fillMaxWidth().heightIn(min=56.dp).clickable{coach("settings")},
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text("AI 与云端服务",style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                        Text(
                            if(hasApiKey)"已填 Key ›" else "未填 Key ›",
                            style=Paper.caption.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),
                            color=if(hasApiKey) Paper.positive else Paper.muted
                        )
                    }
                    if(onSync!=null){
                        Rule()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(enabled=!syncing){
                                syncing=true;status="正在同步云端记录…";statusError=false
                                scope.launch {
                                    val res=try{ onSync() } finally { syncing=false }
                                    status=res
                                    statusError=res.startsWith("请先") || res.startsWith("未能")
                                }
                            },
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            Text("云端同步",style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                            Text(if(syncing)"同步中…" else "立即同步 ›",style=Paper.caption.copy(fontSize=13.sp),color=Paper.muted)
                        }
                    }
                    Rule()
                    Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("本地备份",style=Paper.subtitle.copy(fontSize=15.sp),modifier=Modifier.weight(1f))
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlineAction("导出"){export.launch("ZaneWorkOut-${d.date}.json")}
                            OutlineAction("导入"){importJson.launch(arrayOf("*/*"))}
                        }
                    }
                }
                if(status.isNotEmpty()){
                    Text(
                        status,
                        style=Paper.caption.copy(fontSize=13.sp),
                        color=if(statusError) Paper.warning else Paper.positive,
                        modifier=Modifier.padding(horizontal=4.dp)
                    )
                }
                Spacer(Modifier.height(32.dp))
            }
        }
        return
    }

    val loggedFigs=remember(d.history){
        d.history.flatMap{it.lifts}.filter{it.completed>0}
            .groupBy{it.fig}.entries.sortedByDescending{it.value.size}.map{it.key}
    }
    val cutoff=remember(period,today){
        when(period){
            "1W" -> today.minusDays(6)
            "1M" -> today.minusDays(29)
            "3M" -> today.minusDays(89)
            else -> null
        }
    }

    Column(Modifier.fillMaxSize().background(Paper.canvas)){
        // Top header
        Row(
            Modifier.fillMaxWidth().padding(start=Paper.gutter,end=12.dp,top=10.dp,bottom=6.dp),
            verticalAlignment=Alignment.CenterVertically
        ){
            Text("我的",style=Paper.display,modifier=Modifier.weight(1f))
            CircleIconButton("设置",containerColor=Paper.elevated,onClick={showSettings=true}){
                Canvas(Modifier.size(18.dp)){
                    val sw=1.7.dp.toPx()
                    drawCircle(Paper.ink,size.width*0.18f,style=Stroke(sw))
                    drawCircle(Paper.ink,size.width*0.33f,style=Stroke(sw))
                    for(i in 0 until 8){
                        val a=i*PI/4.0
                        val p1=center+Offset(cos(a).toFloat(),sin(a).toFloat())*(size.width*0.33f)
                        val p2=center+Offset(cos(a).toFloat(),sin(a).toFloat())*(size.width*0.44f)
                        drawLine(Paper.ink,p1,p2,sw*1.15f,StrokeCap.Round)
                    }
                }
            }
        }

        // Two-view segmented switch
        SegmentedPill(
            options=listOf("数据趋势","日历记录"),
            selectedIndex=profileTab,
            onSelect={profileTab=it},
            modifier=Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=6.dp)
        )

        Box(Modifier.fillMaxWidth().weight(1f)){
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(14.dp)
        ){
            if(profileTab==0){
                val activeFig=if(trendFig.isNotEmpty() && trendFig in loggedFigs) trendFig else ""

                // Metric scope pills (hide lone "正式组数" pill when there are no logged exercises)
                if(loggedFigs.isNotEmpty()){
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal=Paper.gutter,vertical=2.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)
                    ){
                        Chip("正式组数",activeFig.isEmpty()){trendFig=""}
                        loggedFigs.forEach{fig->
                            val ex=t.exercises[fig] ?: return@forEach
                            Chip(ex.zh,activeFig==fig){trendFig=fig}
                        }
                    }
                }

                if(activeFig.isEmpty()){
                    // Completed working sets per training day
                    val doneSessions=remember(d.history,cutoff,today){
                        d.history.filter{s->
                            s.count>0 && runCatching{LocalDate.parse(s.date)}.getOrNull()?.let{dt->
                                !dt.isAfter(today) && (cutoff==null || !dt.isBefore(cutoff))
                            }==true
                        }.sortedBy{it.date}
                    }
                    val totalSets=doneSessions.sumOf{it.count}
                    val average=if(doneSessions.isEmpty())"—" else String.format(Locale.US,"%.1f",totalSets.toDouble()/doneSessions.size)
                    val spanWeeks=remember(doneSessions,period,today){
                        when(period){
                            "1W" -> 1.0
                            "1M" -> 30.0/7.0
                            "3M" -> 90.0/7.0
                            else -> {
                                val first=doneSessions.firstOrNull()?.let{runCatching{LocalDate.parse(it.date)}.getOrNull()}
                                if(first==null) 1.0
                                else (ChronoUnit.DAYS.between(first,today).toDouble()+1.0).coerceAtLeast(7.0)/7.0
                            }
                        }
                    }
                    val freqText=String.format(Locale.US,"%.1f",doneSessions.size/spanWeeks)
                    val chartPts=remember(doneSessions){
                        doneSessions.map{s->s.date.takeLast(5) to s.count.toFloat()}
                    }
                    var scrubIndex by remember(period,activeFig,chartPts.size){mutableStateOf<Int?>(null)}
                    val periodLabel=when(period){"1W"->"近 7 日正式组数";"1M"->"近 30 日正式组数";"3M"->"近 90 日正式组数";else->"累计正式组数"}
                    val headline=TrendScrubber.headlineForSets(periodLabel,totalSets.toString(),chartPts,scrubIndex)

                    // Hero figure directly on cream canvas (live-linked with chart scrubber)
                    Column(Modifier.padding(horizontal=Paper.gutter)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(
                                headline.caption,
                                style=Paper.caption.copy(fontWeight=if(headline.isScrubbing) FontWeight.SemiBold else FontWeight.Normal),
                                color=if(headline.isScrubbing) Paper.positive else Paper.muted,
                                modifier=Modifier.weight(1f)
                            )
                            if(chartPts.isNotEmpty() && !headline.isScrubbing){
                                Text(headline.curveHint,style=Paper.micro,color=Paper.tertiary)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row{
                            Text(headline.valueText,style=Paper.heroStat.copy(fontSize=40.sp,lineHeight=44.sp),color=Paper.ink,modifier=Modifier.alignByBaseline())
                            Text(" 组",style=Paper.subtitle,color=Paper.tertiary,modifier=Modifier.padding(start=4.dp).alignByBaseline())
                        }
                    }

                    if(chartPts.isEmpty()){
                        Box(Modifier.padding(horizontal=Paper.gutter)){
                            StudioCard(modifier=Modifier.fillMaxWidth()){
                                Text("暂无该周期训练记录",style=Paper.subtitle,color=Paper.ink)
                                Spacer(Modifier.height(4.dp))
                                Text("完成一次训练后即可查看趋势曲线。",style=Paper.caption,color=Paper.muted)
                                Spacer(Modifier.height(14.dp))
                                PrimaryAction("前往今日训练",onClick=onGoToday)
                            }
                        }
                    } else {
                        SmoothAreaChart(points=chartPts,unit="组",scrubIndex=scrubIndex,onScrub={scrubIndex=it})
                    }

                    // Period selector strip below chart (Reference #2 rhythm)
                    val periods=listOf("1W","1M","3M","ALL")
                    SegmentedPill(
                        options=periods,
                        selectedIndex=periods.indexOf(period).coerceAtLeast(0),
                        onSelect={period=periods[it]},
                        modifier=Modifier.fillMaxWidth().padding(horizontal=Paper.gutter)
                    )

                    // 2x2 Statistics grid
                    Column(Modifier.padding(horizontal=Paper.gutter),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        SectionEyebrow("统计概览",modifier=Modifier.padding(top=4.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            StatCard("${doneSessions.size}","训练天数",Modifier.weight(1f))
                            StatCard("${doneSessions.flatMap{it.lifts}.filter{it.completed>0}.distinctBy{it.fig}.size}","练过的动作",Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            StatCard(average,"平均每次组数",Modifier.weight(1f))
                            StatCard(freqText,"每周频率 (天/周)",Modifier.weight(1f))
                        }
                    }
                } else {
                    // Single exercise trend mode
                    val ex=t.exercises[activeFig]
                    val fullStats=remember(d.history,activeFig){d.exerciseStats(activeFig)}
                    val filteredPts=remember(fullStats,cutoff,today){
                        fullStats?.points?.filter{pt->
                            runCatching{LocalDate.parse(pt.date)}.getOrNull()?.let{dt->
                                !dt.isAfter(today) && (cutoff==null || !dt.isBefore(cutoff))
                            }==true
                        }.orEmpty()
                    }
                    val use1Rm=filteredPts.any{it.est1RmKg>0.0} || (fullStats?.best1RmKg ?: 0.0)>0.0
                    val heroVal=when{
                        filteredPts.isNotEmpty() && use1Rm -> String.format(Locale.US,"%.1f",filteredPts.last().est1RmKg)
                        filteredPts.isNotEmpty() -> filteredPts.last().bestReps.toString()
                        fullStats!=null && use1Rm -> String.format(Locale.US,"%.1f",fullStats.best1RmKg)
                        else -> "—"
                    }
                    val chartPts=remember(filteredPts,use1Rm){
                        filteredPts.map{it.date.takeLast(5) to (if(use1Rm) it.est1RmKg.toFloat() else it.bestReps.toFloat())}
                    }
                    var scrubIndex by remember(period,activeFig,chartPts.size){mutableStateOf<Int?>(null)}
                    val headline=TrendScrubber.headlineForExercise(ex?.zh.orEmpty(),use1Rm,heroVal,chartPts,scrubIndex)

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal=Paper.gutter),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Column(Modifier.weight(1f)){
                            Text(
                                headline.caption,
                                style=Paper.caption.copy(fontWeight=if(headline.isScrubbing) FontWeight.SemiBold else FontWeight.Normal),
                                color=if(headline.isScrubbing) Paper.positive else Paper.muted
                            )
                            Spacer(Modifier.height(2.dp))
                            Row{
                                Text(headline.valueText,style=Paper.heroStat.copy(fontSize=40.sp,lineHeight=44.sp),color=Paper.ink,modifier=Modifier.alignByBaseline())
                                Text(if(use1Rm)" kg" else " 次",style=Paper.subtitle,color=Paper.tertiary,modifier=Modifier.padding(start=4.dp).alignByBaseline())
                            }
                        }
                        OutlineAction("看 3D ›"){onOpenExercise(activeFig)}
                    }

                    if(chartPts.isEmpty()){
                        Box(Modifier.padding(horizontal=Paper.gutter)){
                            StudioCard(modifier=Modifier.fillMaxWidth()){
                                Text("该周期暂无此动作记录",style=Paper.caption,color=Paper.muted)
                            }
                        }
                    } else {
                        SmoothAreaChart(points=chartPts,unit=if(use1Rm)"kg" else "次",scrubIndex=scrubIndex,onScrub={scrubIndex=it})
                    }

                    val periods=listOf("1W","1M","3M","ALL")
                    SegmentedPill(
                        options=periods,
                        selectedIndex=periods.indexOf(period).coerceAtLeast(0),
                        onSelect={period=periods[it]},
                        modifier=Modifier.fillMaxWidth().padding(horizontal=Paper.gutter)
                    )

                    if(fullStats!=null){
                        Column(Modifier.padding(horizontal=Paper.gutter),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            SectionEyebrow("统计概览",modifier=Modifier.padding(top=4.dp))
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                StatCard(
                                    if(fullStats.best1RmKg>0.0) String.format(Locale.US,"%.1f",fullStats.best1RmKg) else "—",
                                    "估算 1RM (kg)",
                                    Modifier.weight(1f)
                                )
                                StatCard(
                                    if(fullStats.bestWeightKg>0.0) fullStats.bestWeightKg.toBigDecimal().stripTrailingZeros().toPlainString() else "自重",
                                    "最高重量 (kg)",
                                    Modifier.weight(1f)
                                )
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                StatCard("${fullStats.sessions}","累计次数",Modifier.weight(1f))
                                StatCard(fullStats.lastBestLabel,"最近最佳",Modifier.weight(1f))
                            }
                        }
                    }
                }

                // 7-day muscle recovery white card
                val load7=remember(d.history,d.date,t.exercises){d.rolling7DayLoad(t.exercises)}
                if(load7.isNotEmpty()){
                    Column(Modifier.padding(horizontal=Paper.gutter),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        SectionEyebrow("近 7 日肌群恢复",modifier=Modifier.padding(top=4.dp))
                        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=18.dp,vertical=14.dp)){
                            Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                                load7.forEach{item->
                                    val agoLabel=when(item.daysSinceLast){
                                        null -> "未练"
                                        0 -> "今天"
                                        1 -> "昨天"
                                        else -> "${item.daysSinceLast}天前"
                                    }
                                    val barColor=when{
                                        item.workingSets7d>=10 -> Paper.chartLine
                                        item.workingSets7d>0 -> Paper.positive
                                        else -> Paper.inset
                                    }
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled=item.workingSets7d>0){
                                                showAllHistory=true
                                                regionFilter=item.region
                                                profileTab=1
                                            }
                                            .padding(vertical=3.dp),
                                        verticalAlignment=Alignment.CenterVertically
                                    ){
                                        Text(
                                            item.region,
                                            style=Paper.subtitle.copy(fontSize=14.sp),
                                            color=Paper.ink,
                                            modifier=Modifier.width(44.dp)
                                        )
                                        Box(Modifier.weight(1f).height(7.dp).clip(Paper.pill).background(Paper.inset)){
                                            val frac=(item.workingSets7d/12f).coerceIn(0f,1f)
                                            if(frac>0f){
                                                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(Paper.pill).background(barColor))
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            "${item.workingSets7d}组 · $agoLabel",
                                            style=Paper.number.copy(fontSize=12.sp),
                                            color=if(item.workingSets7d>0) Paper.ink else Paper.tertiary,
                                            modifier=Modifier.widthIn(min=72.dp),
                                            maxLines=1
                                        )
                                        if(item.workingSets7d>0){
                                            Text(" ›",style=Paper.caption,color=Paper.tick)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // View 1: 日历记录
                Column(
                    Modifier.fillMaxWidth().padding(horizontal=Paper.gutter),
                    verticalArrangement=Arrangement.spacedBy(12.dp)
                ){
                    // Pure-white Month Calendar Card
                    StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(horizontal=14.dp,vertical=14.dp)){
                        Row(
                            Modifier.fillMaxWidth().padding(bottom=10.dp),
                            verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.SpaceBetween
                        ){
                            CircleIconButton("上月",size=36.dp,containerColor=Paper.inset,onClick={switchMonth(ym.minusMonths(1))}){
                                Text("‹",style=Paper.title,color=Paper.ink)
                            }
                            Text(month,style=Paper.title.copy(fontFamily=Paper.mono,fontSize=16.sp),color=Paper.ink)
                            CircleIconButton(
                                "下月",
                                size=36.dp,
                                containerColor=Paper.inset,
                                enabled=canNext,
                                onClick={switchMonth(ym.plusMonths(1))}
                            ){
                                Text("›",style=Paper.title,color=if(canNext) Paper.ink else Paper.tick)
                            }
                        }
                        val offset=ym.atDay(1).dayOfWeek.value-1
                        Row(Modifier.fillMaxWidth().padding(bottom=6.dp)){
                            "一二三四五六日".forEach{ch->
                                Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                                    Text(ch.toString(),style=Paper.caption.copy(fontSize=11.5.sp),color=Paper.tertiary)
                                }
                            }
                        }
                        repeat((offset+ym.lengthOfMonth()+6)/7){w->
                            Row(Modifier.fillMaxWidth()){
                                repeat(7){i->
                                    val n=w*7+i-offset+1
                                    if(n !in 1..ym.lengthOfMonth()){
                                        Spacer(Modifier.weight(1f).height(44.dp))
                                    } else {
                                        val iso=ym.atDay(n).toString()
                                        val active=iso==date
                                        val record=d.days[iso]
                                        val hasDone=record!=null && record.count>0
                                        val isTodayCell=iso==d.date
                                        Box(
                                            Modifier.weight(1f).height(44.dp)
                                                .clickable{date=iso}
                                                .semantics{contentDescription=iso;selected=active},
                                            contentAlignment=Alignment.Center
                                        ){
                                            Box(
                                                Modifier.size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(if(active) Paper.action else Color.Transparent),
                                                contentAlignment=Alignment.Center
                                            ){
                                                Column(horizontalAlignment=Alignment.CenterHorizontally){
                                                    Text(
                                                        n.toString(),
                                                        style=Paper.number.copy(
                                                            fontSize=13.5.sp,
                                                            lineHeight=16.sp,
                                                            fontWeight=if(active || isTodayCell || hasDone) FontWeight.SemiBold else FontWeight.Normal
                                                        ),
                                                        color=when{
                                                            active -> Paper.onAction
                                                            isTodayCell -> Paper.positive
                                                            else -> Paper.ink
                                                        }
                                                    )
                                                    if(hasDone){
                                                        Spacer(Modifier.height(2.dp))
                                                        Box(
                                                            Modifier.size(4.5.dp).clip(CircleShape)
                                                                .background(if(active) Paper.chartLine else Paper.positive)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Selected Day Summary Card
                    val selectedRecord=d.days[date]
                    if(selectedRecord!=null && selectedRecord.lifts.isNotEmpty()){
                        val pDate=runCatching{LocalDate.parse(date)}.getOrNull()
                        val shortDate=if(pDate!=null)"${pDate.monthValue}月${pDate.dayOfMonth}日 周"+"一二三四五六日"[pDate.dayOfWeek.value-1] else date
                        val canonicalOrder=listOf("胸","背","肩","腿","臀","手臂","核心")
                        val regions=selectedRecord.regionBreakdown(t.exercises).sortedBy{canonicalOrder.indexOf(it.region).let{i->if(i<0)99 else i}}
                        StudioCard(
                            modifier=Modifier.fillMaxWidth(),
                            contentPadding=PaddingValues(horizontal=18.dp,vertical=14.dp),
                            onClick={detailDate=date}
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Text(shortDate,style=Paper.subtitle,color=Paper.ink)
                                        Spacer(Modifier.width(8.dp))
                                        Text("${selectedRecord.count} 组",style=Paper.number.copy(fontSize=13.sp,fontWeight=FontWeight.SemiBold),color=Paper.positive)
                                    }
                                    if(regions.isNotEmpty()){
                                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                            regions.take(4).forEach{r->
                                                Box(
                                                    Modifier.clip(Paper.pill).background(Paper.tint)
                                                        .padding(horizontal=9.dp,vertical=3.dp)
                                                ){
                                                    Text(
                                                        if(selectedRecord.count>0 && r.completedSets>0)"${r.region} ${r.completedSets}组" else r.region,
                                                        style=Paper.caption.copy(fontSize=11.5.sp,fontWeight=FontWeight.SemiBold),
                                                        color=Paper.positive
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Text("明细 ›",style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.ink)
                            }
                        }
                    } else {
                        StudioCard(
                            modifier=Modifier.fillMaxWidth(),
                            containerColor=Paper.inset,
                            contentPadding=PaddingValues(horizontal=18.dp,vertical=12.dp),
                            elevation=0.dp
                        ){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(
                                    if(date==d.date)"今日暂无训练记录" else "$date · 无记录",
                                    style=Paper.caption,
                                    color=Paper.muted,
                                    modifier=Modifier.weight(1f)
                                )
                                if(date!=d.date){
                                    QuietAction("回到今天",color=Paper.positive,align=Alignment.CenterEnd){
                                        switchMonth(currentMonth);date=d.date
                                    }
                                }
                            }
                        }
                    }

                    // History list header & scope switch
                    val scopeSessions=remember(d.history,month,showAllHistory){
                        if(showAllHistory) d.history.filter{it.lifts.isNotEmpty()}
                        else d.history.filter{it.date.startsWith(month) && it.lifts.isNotEmpty()}
                    }
                    val regionStats=remember(scopeSessions,t.exercises){
                        scopeSessions.monthlyRegionStats(t.exercises)
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top=6.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        Text("训练记录",style=Paper.eyebrow,color=Paper.tertiary,modifier=Modifier.weight(1f))
                        SegmentedPill(
                            options=listOf("本月","全部"),
                            selectedIndex=if(showAllHistory) 1 else 0,
                            onSelect={idx->
                                showAllHistory=(idx==1)
                                if(!showAllHistory) regionFilter=null
                            },
                            compact=true
                        )
                    }

                    if(regionStats.isNotEmpty()){
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement=Arrangement.spacedBy(8.dp)
                        ){
                            Chip("全部",regionFilter==null){regionFilter=null}
                            regionStats.forEach{stat->
                                Chip("${stat.region} ${stat.completedSets}",regionFilter==stat.region){
                                    regionFilter=if(regionFilter==stat.region) null else stat.region
                                }
                            }
                        }
                    }

                    val filteredSessions=remember(scopeSessions,regionFilter,t.exercises){
                        if(regionFilter==null) scopeSessions
                        else scopeSessions.filter{sess->sess.regionBreakdown(t.exercises).any{it.region==regionFilter}}
                    }
                    if(filteredSessions.isEmpty()){
                        StudioCard(modifier=Modifier.fillMaxWidth()){
                            Text(
                                when{
                                    regionFilter!=null && showAllHistory -> "暂无「$regionFilter」记录"
                                    regionFilter!=null -> "本月无「$regionFilter」记录"
                                    showAllHistory -> "暂无训练记录"
                                    else -> "本月暂无训练记录"
                                },
                                style=Paper.caption,
                                color=Paper.muted
                            )
                            Spacer(Modifier.height(6.dp))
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
                            val canonicalOrder=listOf("胸","背","肩","腿","臀","手臂","核心")
                            val regions=sess.regionBreakdown(t.exercises).sortedBy{canonicalOrder.indexOf(it.region).let{i->if(i<0)99 else i}}
                            val hasCompletedRegion=sess.count>0 && regions.any{it.completedSets>0}
                            val regionLine=if(hasCompletedRegion) regions.joinToString(" · "){r->
                                if(r.completedSets>0)"${r.region} ${r.completedSets}组" else r.region
                            } else "${sess.lifts.size} 项动作"
                            StudioCard(
                                modifier=Modifier.fillMaxWidth(),
                                shape=RoundedCornerShape(18.dp),
                                contentPadding=PaddingValues(horizontal=18.dp,vertical=14.dp),
                                onClick={date=sess.date;detailDate=sess.date}
                            ){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Text(dateLabel,style=Paper.number.copy(fontSize=13.5.sp,fontWeight=FontWeight.SemiBold),color=Paper.ink)
                                            if(sess.date==d.date){
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "今日",
                                                    style=Paper.caption.copy(fontSize=10.5.sp,fontWeight=FontWeight.SemiBold),
                                                    color=Paper.positive,
                                                    modifier=Modifier.clip(Paper.pill).background(Paper.tint).padding(horizontal=6.dp,vertical=2.dp)
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                sess.title.ifBlank{"自由训练"},
                                                style=Paper.caption,
                                                color=Paper.muted,
                                                maxLines=1,
                                                overflow=TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            regionLine,
                                            style=Paper.caption,
                                            color=if(sess.count>0) Paper.positive else Paper.muted,
                                            maxLines=1,
                                            overflow=TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(horizontalAlignment=Alignment.End){
                                        Text(
                                            "${sess.count} 组",
                                            style=Paper.number.copy(fontSize=14.sp,fontWeight=FontWeight.SemiBold),
                                            color=if(sess.count>0) Paper.ink else Paper.muted
                                        )
                                        Text("${sess.activeExercises} 项",style=Paper.micro,color=Paper.tertiary)
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text("›",style=Paper.title,color=Paper.tick)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(44.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent,Paper.canvas))))
        }
    }
}

@Composable private fun StatCard(value:String, label:String, modifier:Modifier=Modifier){
    StudioCard(
        modifier=modifier,
        shape=Paper.card,
        contentPadding=PaddingValues(horizontal=18.dp,vertical=16.dp)
    ){
        Text(
            value,
            style=Paper.heroStat.copy(fontSize=24.sp,lineHeight=28.sp),
            color=Paper.ink,
            maxLines=1,
            overflow=TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(label,style=Paper.caption.copy(fontSize=12.5.sp),color=Paper.muted,maxLines=1)
    }
}

@Composable private fun SmoothAreaChart(
    points:List<Pair<String,Float>>,
    unit:String,
    scrubIndex:Int?=null,
    onScrub:(Int?)->Unit={}
){
    if(points.isEmpty()) return
    val haptic=LocalHapticFeedback.current
    val onScrubLatest by rememberUpdatedState(onScrub)
    val values=points.map{it.second}
    val rawMax=values.maxOrNull() ?: 1f
    val rawMin=values.minOrNull() ?: 0f
    val pad=(rawMax-rawMin).coerceAtLeast(if(unit=="kg") 10f else 2f)*0.24f
    val vMax=rawMax+pad
    val vMin=(rawMin-pad).coerceAtLeast(0f)
    val span=(vMax-vMin).coerceAtLeast(1f)
    val lineCol=Paper.chartLine
    val dotHalo=Paper.elevated
    val guideCol=Paper.strong

    Column(Modifier.fillMaxWidth()){
        Canvas(
            Modifier.fillMaxWidth().height(176.dp)
                .pointerInput(points.size){
                    awaitEachGesture {
                        val down=awaitFirstDown(requireUnconsumed=false)
                        var lastIdx=TrendScrubber.indexForFraction(down.position.x/size.width.coerceAtLeast(1),points.size)
                        onScrubLatest(lastIdx)
                        drag(down.id){ change->
                            val nextIdx=TrendScrubber.indexForFraction(change.position.x/size.width.coerceAtLeast(1),points.size)
                            if(nextIdx!=lastIdx){
                                lastIdx=nextIdx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScrubLatest(nextIdx)
                            }
                            change.consume()
                        }
                        onScrubLatest(null)
                    }
                }
        ){
            val padTop=18.dp.toPx()
            val padBottom=12.dp.toPx()
            val usableH=(size.height-padTop-padBottom).coerceAtLeast(1f)

            val coords=if(values.size==1){
                val y=padTop+usableH*0.42f
                listOf(Offset(0f,y), Offset(size.width*0.5f,y), Offset(size.width,y))
            } else {
                values.mapIndexed{i,v->
                    val x=size.width*i/(values.size-1)
                    val y=padTop+usableH*(1f-((v-vMin)/span).coerceIn(0f,1f))
                    Offset(x,y)
                }
            }

            val linePath=Path().apply{
                moveTo(coords.first().x, coords.first().y)
                for(i in 0 until coords.lastIndex){
                    val p0=coords[i]
                    val p1=coords[i+1]
                    val cx=p0.x+(p1.x-p0.x)*0.45f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            val areaPath=Path().apply{
                addPath(linePath)
                lineTo(coords.last().x, size.height)
                lineTo(coords.first().x, size.height)
                close()
            }

            drawPath(
                areaPath,
                brush=Brush.verticalGradient(
                    colors=listOf(lineCol.copy(alpha=0.30f), lineCol.copy(alpha=0.05f), Color.Transparent),
                    startY=padTop,
                    endY=size.height
                )
            )
            drawPath(
                linePath,
                color=lineCol,
                style=Stroke(width=2.8.dp.toPx(), cap=StrokeCap.Round, join=StrokeJoin.Round)
            )

            val activeIdx=scrubIndex?.coerceIn(0,values.lastIndex)
            val marker=when{
                values.size==1 -> coords[1]
                activeIdx!=null -> coords[activeIdx]
                else -> coords.last()
            }
            if(activeIdx!=null){
                drawLine(
                    color=guideCol,
                    start=Offset(marker.x, padTop*0.5f),
                    end=Offset(marker.x, size.height),
                    strokeWidth=1.dp.toPx()
                )
            }
            drawCircle(dotHalo, if(activeIdx!=null) 8.5.dp.toPx() else 7.dp.toPx(), marker)
            drawCircle(lineCol, if(activeIdx!=null) 5.5.dp.toPx() else 4.5.dp.toPx(), marker)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal=Paper.gutter),
            horizontalArrangement=Arrangement.SpaceBetween
        ){
            Text(points.first().first,style=Paper.micro.copy(fontSize=10.5.sp),color=Paper.tertiary)
            if(points.size>1){
                Text(points.last().first,style=Paper.micro.copy(fontSize=10.5.sp),color=Paper.muted)
            }
        }
    }
}
