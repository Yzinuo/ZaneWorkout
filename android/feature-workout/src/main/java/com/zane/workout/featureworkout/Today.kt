package com.zane.workout.featureworkout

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

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Sheet(close:()->Unit,content:@Composable ColumnScope.()->Unit){
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        shape=Paper.card,containerColor=Paper.elevated,contentColor=Paper.ink,dragHandle={
            Box(Modifier.padding(vertical=12.dp).size(34.dp,2.5.dp).background(Paper.strong,Paper.corner))
        }){
        Column(Modifier.padding(horizontal=Paper.gutter).imePadding().navigationBarsPadding().padding(bottom=18.dp),content=content)
    }
}

@Composable fun Today(t:Training,d:Diary,open:(String,Boolean)->Unit){
    val day=d.today
    val list=rememberLazyListState()
    val focus=LocalFocusManager.current
    var modal by rememberSaveable(d.date){mutableStateOf("")}
    var target by rememberSaveable(d.date){mutableStateOf("")}
    var selected by rememberSaveable(d.date){mutableStateOf("")}
    var showSource by remember(selected){mutableStateOf(false)}
    var ask by remember {mutableStateOf<String?>(null)}
    var commit by remember {mutableStateOf<()->Unit>({})}
    var jump by remember {mutableIntStateOf(-1)}
    var restStartedAtMs by rememberSaveable(d.date){mutableLongStateOf(0L)}
    var restElapsed by remember{mutableIntStateOf(0)}
    var doneStretchCsv by rememberSaveable(d.date){mutableStateOf("")}
    val doneStretches=remember(doneStretchCsv){doneStretchCsv.split(',').filter{it.isNotEmpty()}.toSet()}
    fun toggleStretch(id:String){
        val next=if(id in doneStretches) doneStretches-id else doneStretches+id
        doneStretchCsv=next.joinToString(",")
    }
    LaunchedEffect(restStartedAtMs){
        if(restStartedAtMs<=0L){restElapsed=0;return@LaunchedEffect}
        while(true){
            restElapsed=((System.currentTimeMillis()-restStartedAtMs)/1000L).toInt().coerceAtLeast(0)
            delay(1000L)
        }
    }
    val plan=t.plans.find{it.code==day.template}
    fun close(){modal="";target="";selected=""}
    fun check(message:String,action:()->Unit){ask=message;commit=action}
    fun save(next:Session){focus.clearFocus();t.edit(next);close()}
    fun apply(next:Session){
        val action={save(next);jump=0}
        if(day.lifts.isEmpty())action()
        else check("替换今日清单？现有 ${day.lifts.size} 个动作、${day.count} 组记录将被清除。",action)
    }
    fun pick(e:Exercise){
        val old=day.lifts.find{it.id==target}
        if(old==null){
            save(day.copy(lifts=day.lifts+Lift(e.fig)))
            jump=day.lifts.size+1
        }else{
            val action={save(day.change(old.copy(fig=e.fig,sets=List(old.sets.size){SetLine()})))}
            if(old.written)check("替换这个动作会清除它的组记录。要继续吗？",action) else action()
        }
    }
    LaunchedEffect(jump){if(jump>=0){list.scrollToItem(jump);jump=-1}}
    val matches=remember(day.lifts.map{it.fig to it.completed},t.book.sex){t.recommend(day,t.book.sex)}
    LazyColumn(state=list,modifier=Modifier.fillMaxSize().padding(horizontal=Paper.gutter),contentPadding=PaddingValues(bottom=44.dp)){
        item(key="heading"){
            val date=LocalDate.parse(day.date)
            val week="周"+"一二三四五六日"[date.dayOfWeek.value-1]
            val totalSets=day.lifts.sumOf{it.sets.size}
            val openCoach=LocalCoach.current
            Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth().padding(top=6.dp,bottom=4.dp)){
                Text("Vesalius",fontFamily=Paper.latin,fontSize=20.sp,color=Paper.ink)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f),contentAlignment=Alignment.CenterStart){
                    if(plan!=null && day.lifts.isNotEmpty()){
                        Text(plan.name,style=Paper.caption,color=Paper.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("${date.monthValue}/${date.dayOfMonth} $week",style=Paper.micro,color=Paper.muted,maxLines=1)
                Spacer(Modifier.width(8.dp))
                OutlineAction("问全书"){ openCoach("ask") }
            }
            Rule(true)
            if(day.lifts.isEmpty()){
                Row(Modifier.fillMaxWidth().padding(top=14.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("今日训练",style=Paper.display,modifier=Modifier.weight(1f))
                    OutlineAction("＋ 添加动作"){modal="pick"}
                }
                Rule()
            } else {
                Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(plan!=null)"D${day.ordinal+1}  ${day.title}" else "自由训练",
                        style=Paper.display.copy(fontSize=23.sp,lineHeight=29.sp),modifier=Modifier.weight(1f),
                        maxLines=1,overflow=TextOverflow.Ellipsis)
                    Spacer(Modifier.width(10.dp))
                    OutlineAction("换课表"){modal="plans"}
                }
                Row(Modifier.fillMaxWidth().padding(bottom=10.dp),horizontalArrangement=Arrangement.SpaceBetween){
                    Row(Modifier.alignByBaseline()){
                        Text(kgText(day.volume),style=Paper.heroStat,color=Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" kg",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                    }
                    Row(Modifier.alignByBaseline()){
                        Text("${day.count}",style=Paper.heroStat.copy(fontSize=24.sp,lineHeight=28.sp),
                            color=if(day.count>0)Paper.positive else Paper.ink,modifier=Modifier.alignByBaseline())
                        Text(" / $totalSets",style=Paper.micro,color=Paper.muted,modifier=Modifier.alignByBaseline())
                    }
                }
                Canvas(Modifier.fillMaxWidth().height(3.dp)){
                    drawRect(Paper.rule)
                    if(totalSets>0)drawRect(Paper.positive,size=size.copy(width=size.width*day.count/totalSets))
                }
                if(restStartedAtMs>0L){
                    val mins=(restElapsed/60).toString().padStart(2,'0')
                    val secs=(restElapsed%60).toString().padStart(2,'0')
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().height(38.dp).clip(Paper.corner)
                        .background(Paper.elevated).border(1.dp,Paper.rule,Paper.corner)
                        .padding(start=12.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.positive))
                        Spacer(Modifier.width(8.dp))
                        Text("组间  $mins:$secs",style=Paper.number.copy(fontSize=13.sp),color=Paper.ink,modifier=Modifier.weight(1f))
                        Box(Modifier.height(38.dp).clickable{restStartedAtMs=System.currentTimeMillis();restElapsed=0}
                            .padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                            Text("重置",style=Paper.caption,color=Paper.muted)
                        }
                        Box(Modifier.size(38.dp).clickable{restStartedAtMs=0L;restElapsed=0}
                            .semantics{contentDescription="关闭计时"},contentAlignment=Alignment.Center){
                            Text("×",style=Paper.label,color=Paper.muted)
                        }
                    }
                }
            }
        }
        if(day.lifts.isEmpty()){
            items(t.plans,key={it.code}){p->PlanRow(p,d){selected=p.code;modal="plans"}}
        }
        itemsIndexed(day.lifts,key={_,it->it.id}){_,lift->
            val e=t.exercises.getValue(lift.fig)
            val reference=remember(lift.fig,d.date){d.last(lift.fig)}
            LiftBlock(e,lift,d.notes[e.fig],reference,
                change={transform->
                    val latest=t.diary.value.days[day.date]?:day
                    latest.lifts.find{it.id==lift.id}?.let { t.edit(latest.change(transform(it))) }
                },view={focus.clearFocus();open(e.fig,it)},
                replace={target=lift.id;modal="pick"},
                delete={check("移除「${e.zh}」及其组记录？"){
                    val latest=t.diary.value.days[day.date]?:day
                    save(latest.copy(lifts=latest.lifts.filterNot{it.id==lift.id}))
                }},
                removeSet={idx->
                    val action={
                        val latest=t.diary.value.days[day.date]?:day
                        latest.lifts.find{it.id==lift.id}?.let{ cur->
                            if(cur.sets.size>1 && idx in cur.sets.indices)
                                t.edit(latest.change(cur.copy(sets=cur.sets.filterIndexed{i,_->i!=idx})))
                        }
                        Unit
                    }
                    if(lift.sets.getOrNull(idx)!=null && lift.sets[idx]!=SetLine())check("删除第 ${idx+1} 组及其数值？",action) else action()
                },
                onSetChecked={restStartedAtMs=System.currentTimeMillis();restElapsed=0})
        }
        if(day.lifts.isNotEmpty()){
            item(key="add"){
                Row(Modifier.padding(top=16.dp,bottom=20.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    OutlineAction("＋ 添加动作"){modal="pick"}
                    Spacer(Modifier.weight(1f))
                    QuietAction("清空今日",align=Alignment.CenterEnd){apply(Session(d.date))}
                }
                Rule(true)
                Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("今日拉伸",style=Paper.title,modifier=Modifier.weight(1f))
                    Text("${doneStretches.size} / ${matches.size}",style=Paper.micro,color=Paper.muted)
                }
            }
            items(matches,key={it.id}){s->
                val isDone=s.id in doneStretches
                Rule()
                Row(Modifier.fillMaxWidth().background(if(isDone)Paper.tint else Color.Transparent)
                    .clickable {selected=s.id;modal="stretch"}.padding(vertical=12.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(width=36.dp,height=44.dp).clickable{toggleStretch(s.id)}
                        .semantics{contentDescription=s.title+"完成";role=Role.Checkbox},
                        contentAlignment=Alignment.CenterStart){
                        Canvas(Modifier.size(20.dp).background(if(isDone)Paper.positive else Paper.elevated,Paper.corner)
                            .border(1.dp,if(isDone)Paper.positive else Paper.strong,Paper.corner)){
                            if(isDone){
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.2f,size.height*.51f),Offset(size.width*.44f,size.height*.74f),2.dp.toPx())
                                drawLine(Color(0xFFFBF8F3),Offset(size.width*.44f,size.height*.74f),Offset(size.width*.81f,size.height*.26f),2.dp.toPx())
                            }
                        }
                    }
                    Column(Modifier.weight(1f)){
                        Text(s.title,style=Paper.subtitle,color=if(isDone)Paper.muted else Paper.ink)
                        Text(s.group,style=Paper.caption.copy(fontSize=12.5.sp),color=Paper.positive,
                            modifier=Modifier.padding(top=2.dp))
                    }
                    Text(s.dose,style=Paper.number.copy(fontSize=13.sp),color=Paper.ink)
                    Text("  ›",style=Paper.title,color=Paper.tick)
                }
            }
        }
    }
    when(modal){
        "plans"->Sheet(::close){
            val p=t.plans.find{it.code==selected}
            if(p==null){
                Row(Modifier.fillMaxWidth().padding(bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("周期课表",style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction("空白日",align=Alignment.CenterEnd){apply(Session(d.date))}
                }
                Rule()
                LazyColumn { items(t.plans){x->PlanRow(x,d){selected=x.code}} }
            }else{
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(p.name,style=Paper.title,modifier=Modifier.weight(1f))
                    QuietAction(if(showSource)"收起" else "出处",color=Paper.muted,align=Alignment.CenterEnd){showSource=!showSource}
                    Spacer(Modifier.width(20.dp))
                    QuietAction("‹ 全部",color=Paper.ink,align=Alignment.CenterEnd){selected=""}
                }
                if(showSource){
                    Text(p.source+" · 原表按部位分配总组数，此处预设每项 3 组 × 8–12 次。",
                        style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(bottom=8.dp))
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn {
                    itemsIndexed(p.days){i,x->
                        val rec=i==d.next(p)
                        Rule()
                        Column(Modifier.fillMaxWidth().background(if(rec)Paper.tint else Color.Transparent)
                            .clickable{apply(p.applyTo(d.date,i))}.padding(horizontal=if(rec)8.dp else 0.dp,vertical=14.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Row(Modifier.width(34.dp),verticalAlignment=Alignment.CenterVertically){
                                    if(rec){
                                        Box(Modifier.size(5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.positive))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text("D${i+1}",style=Paper.micro,color=if(rec)Paper.positive else Paper.muted)
                                }
                                Text(x.title,style=Paper.label,modifier=Modifier.weight(1f))
                                Text("${x.items.size} 项 · ${x.items.sumOf{it.sets}} 组 ›",
                                    style=Paper.micro,color=if(rec)Paper.positive else Paper.muted)
                            }
                            Text(x.items.joinToString(" / "){t.exercises.getValue(it.fig).zh.toCharArray().joinToString("\u2060")},
                                style=Paper.caption.copy(fontSize=12.5.sp,lineHeight=18.sp),color=Paper.muted,
                                modifier=Modifier.padding(start=34.dp,top=4.dp))
                            if(showSource)x.items.forEach{item->
                                Text(item.source,style=Paper.caption,color=Paper.muted,
                                    modifier=Modifier.padding(start=34.dp,top=8.dp))
                            }
                        }
                    }
                }
            }
        }
        "pick"->Sheet(::close){ Picker(t,day.lifts.find{it.id==target}?.fig,::pick) }
        "stretch"->Sheet(::close){
            val cur=t.stretches.first{it.id==selected}
            val nextIdx=matches.indexOfFirst{it.id==cur.id}.let{ if(it>=0 && matches.size>1)(it+1)%matches.size else -1 }
            StretchDetail(
                t=t,
                start=cur,
                done=cur.id in doneStretches,
                onToggleDone={toggleStretch(cur.id)},
                onNext=if(nextIdx>=0) ({selected=matches[nextIdx].id}) else null
            )
        }
    }
    ask?.let { msg->
        androidx.compose.ui.window.Dialog(onDismissRequest={ask=null}){
            Column(Modifier.background(Paper.elevated,Paper.card).border(1.dp,Paper.strong,Paper.card).padding(20.dp)){
                Text(msg,style=Paper.label)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",align=Alignment.CenterEnd){ask=null}
                    Spacer(Modifier.width(16.dp))
                    PrimaryAction("确认"){ask=null;commit()}
                }
            }
        }
    }
}

@Composable private fun PlanRow(p:Plan,d:Diary,choose:()->Unit){
    val next=d.next(p)
    Row(Modifier.fillMaxWidth().clickable(onClick=choose).padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.width(38.dp).alignByBaseline()){
            Text("${p.days.size}",style=Paper.number.copy(fontSize=22.sp),color=Paper.ink,modifier=Modifier.alignByBaseline())
            Text("天",style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(start=2.dp).alignByBaseline())
        }
        Column(Modifier.weight(1f).padding(horizontal=10.dp)){
            Text(p.name,style=Paper.subtitle)
            Text("D${next+1}  "+p.days[next].title,style=Paper.caption,color=Paper.muted,
                modifier=Modifier.padding(top=2.dp))
        }
        Text("›",style=Paper.title,color=Paper.tick)
    }
    Rule()
}

@Composable private fun Picker(t:Training,fig:String?,pick:(Exercise)->Unit){
    var q by rememberSaveable{mutableStateOf("")}
    val index=remember{AtlasIndex(t.catalog)}
    val recommended=remember(fig){fig?.let(t::substitutes).orEmpty()}
    Text(if(fig==null)"添加动作" else "替换 · "+t.exercises.getValue(fig).zh,style=Paper.title)
    BasicTextField(q,{q=it},singleLine=true,modifier=Modifier.fillMaxWidth().padding(vertical=12.dp)
        .background(Paper.inset,Paper.corner).border(1.dp,Paper.rule,Paper.corner).heightIn(min=48.dp).padding(horizontal=12.dp,vertical=12.dp)
        .semantics{contentDescription="搜索训练动作"},textStyle=Paper.label.copy(color=Paper.ink),
        decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){
            if(q.isEmpty())Text("搜动作、部位或器械",style=Paper.label,color=Paper.muted)
            inner()
        }})
    val hits=remember(q){index.search(q).filter{it.kind!=Match.RISK && it.kind!=Match.ISSUE}.map{it.exercise}.filter{it.fig!=fig}}
    val sameRegion=if(recommended.isEmpty() && fig!=null)
        hits.filter{it.region==t.exercises.getValue(fig).region}.sortedByDescending{
            it.zh.takeLast(2)==t.exercises.getValue(fig).zh.takeLast(2)
        } else emptyList()
    val top=if(q.isBlank())recommended.ifEmpty{sameRegion} else emptyList()
    val reason=if(recommended.isEmpty())"同部位备选" else "相同主练肌群"
    if(redFlag(q))Text(STOP,color=Paper.warning,style=Paper.label) else LazyColumn(Modifier.heightIn(max=440.dp)){
        if(hits.isEmpty())item{Text("没有匹配的动作",style=Paper.label,color=Paper.muted,modifier=Modifier.padding(vertical=12.dp))}
        for((name,options) in listOf(reason to top,"全部动作" to hits-top.toSet())){
            if(options.isEmpty())continue
            item{Text(name,style=Paper.caption,color=Paper.action,modifier=Modifier.padding(top=10.dp,bottom=6.dp))}
            items(options){e->
                Rule()
                Row(Modifier.fillMaxWidth().clickable{pick(e)}.heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(e.zh,style=Paper.label,modifier=Modifier.weight(1f))
                    Text(e.region+" · "+e.equipment,style=Paper.caption,color=Paper.muted)
                }
            }
        }
    }
}
