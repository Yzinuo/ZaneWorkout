package com.zane.workout.featureatlas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*

internal val plates=intArrayOf(
    R.drawable.plate_001,
    R.drawable.plate_002,
    R.drawable.plate_003,
    R.drawable.plate_004,
    R.drawable.plate_005,
    R.drawable.plate_006,
    R.drawable.plate_007,
    R.drawable.plate_008,
    R.drawable.plate_009,
    R.drawable.plate_010,
    R.drawable.plate_011,
    R.drawable.plate_012,
    R.drawable.plate_013,
    R.drawable.plate_014,
    R.drawable.plate_015,
    R.drawable.plate_016,
    R.drawable.plate_017,
    R.drawable.plate_018,
    R.drawable.plate_019,
    R.drawable.plate_020,
    R.drawable.plate_021,
    R.drawable.plate_022,
    R.drawable.plate_023,
    R.drawable.plate_024,
    R.drawable.plate_025,
    R.drawable.plate_026,
    R.drawable.plate_027,
    R.drawable.plate_028,
    R.drawable.plate_029,
    R.drawable.plate_030,
    R.drawable.plate_031,
    R.drawable.plate_032,
    R.drawable.plate_033,
    R.drawable.plate_034,
    R.drawable.plate_035,
    R.drawable.plate_036,
    R.drawable.plate_037,
    R.drawable.plate_038,
    R.drawable.plate_039,
    R.drawable.plate_040
)
fun exercisePlateRes(fig:String):Int = plates[(fig.takeLast(3).toIntOrNull() ?: 1).coerceIn(1,plates.size)-1]
internal fun Exercise.plate()=exercisePlateRes(fig)

@Composable internal fun SafetyNotice(){
    Text(STOP,Modifier.fillMaxWidth().background(Paper.warnFill).padding(14.dp),style=Paper.label,color=Paper.warning)
}

@Composable fun Atlas(
    catalog:Catalog,
    book:Notebook,
    notes:Map<String,String> = emptyMap(),
    add:(Exercise)->Unit,
    noted:(String,String)->Unit,
    fullscreen:(Boolean)->Unit,
    statsOf:(String)->ExercisePersonalStats?={null}
) {
    val index=remember(catalog){AtlasIndex(catalog)}
    var current by rememberSaveable { mutableStateOf<String?>(null) }
    var initialCue by rememberSaveable { mutableStateOf<Int?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf("全部") }
    var sex by remember { mutableStateOf(book.sex) }
    var favorites by remember {mutableStateOf(book.favorites)}
    var recent by remember {mutableStateOf(book.recent())}
    LaunchedEffect(Unit){
        sex=book.sex
        favorites=book.favorites
        recent=book.recent()
    }
    val openCoach=LocalCoach.current
    val scroll=rememberLazyListState()
    val filterScroll=rememberScrollState()
    val focus=LocalFocusManager.current
    var expanded by rememberSaveable(query,region){ mutableStateOf(false) }
    // Returning from detail must not reorder the user's list.
    val history=remember(query,region){ recent }
    val item=catalog.exercises.find{it.fig==current}
    LaunchedEffect(current){fullscreen(item!=null)}
    fun visit(e:Exercise,cue:Int?=null){
        focus.clearFocus()
        recent=book.visit(e.fig)
        initialCue=cue
        current=e.fig
    }
    // Keep this effect in composition while detail is open. Return preserves the list offset.
    LaunchedEffect(query,region){scroll.scrollToItem(0)}
    if(item!=null) {
        BackHandler { current=null }
        Detail(item,catalog.nodes.getValue(sex),sex,book,initialCue,item.fig in favorites,
            toggleFavorite={
                favorites=if(item.fig in favorites) favorites-item.fig else favorites+item.fig
                book.favorites=favorites
            },switch={
                sex=if(sex=="Male") "Female" else "Male"
                book.sex=sex
            },back={current=null},add={current=null;fullscreen(false);add(item)},noted=noted,
            savedNote=notes[item.fig] ?: book.note(item.fig),
            stats=statsOf(item.fig))
        return
    }
    val all=remember(query,region){
        val hits=index.search(query)
        if(query.isBlank())hits else hits.sortedWith(compareBy<Hit> { it.kind }.thenBy {
            history.indexOf(it.exercise.fig).takeIf { i->i>=0 } ?: Int.MAX_VALUE
        })
    }
    val results=remember(all,region,favorites) {
        all.filter { region=="全部" || (region=="3D 动画" && it.exercise.motion!=null) || it.exercise.region==region || (region=="收藏"&&it.exercise.fig in favorites) }
    }
    val plain=query.isBlank()&&region=="全部"
    val danger=redFlag(query)
    val risks=results.filter {it.kind==Match.RISK}
    val ordinary=results.filterNot {it.kind==Match.RISK}
    Column(Modifier.fillMaxSize()) {
        if(danger)Box(Modifier.padding(horizontal=Paper.gutter,vertical=8.dp)){SafetyNotice()}
        Row(Modifier.fillMaxWidth().padding(horizontal=Paper.gutter,vertical=10.dp).padding(top=4.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text("动作解剖库",style=Paper.display,modifier=Modifier.weight(1f))
            OutlineAction("问全书"){openCoach("ask")}
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=Paper.gutter).clip(Paper.corner)
            .background(Paper.inset).border(1.dp,Paper.rule,Paper.corner).heightIn(min=48.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Canvas(Modifier.padding(start=12.dp,end=10.dp).size(18.dp)) {
                drawCircle(Paper.muted,size.width*.33f,center=Offset(size.width*.41f,size.height*.41f),style=Stroke(1.5.dp.toPx()))
                drawLine(Paper.muted,Offset(size.width*.66f,size.height*.66f),Offset(size.width*.96f,size.height*.96f),1.5.dp.toPx())
            }
            BasicTextField(query,{query=it},modifier=Modifier.weight(1f).heightIn(min=46.dp),
                singleLine=true,textStyle=Paper.label.copy(fontSize=15.sp,color=Paper.ink),cursorBrush=SolidColor(Paper.action),
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={focus.clearFocus()}),
                decorationBox={ field -> Box(contentAlignment=Alignment.CenterStart) {
                    if(query.isEmpty())Text("搜动作、肌群或器械",style=Paper.label,color=Paper.muted)
                    field()
                } })
            if(query.isNotEmpty())QuietAction("清空",align=Alignment.Center,modifier=Modifier.padding(horizontal=12.dp)){query=""}
        }
        if(danger)return@Column
        Box(Modifier.fillMaxWidth()){
            Row(Modifier.fillMaxWidth().horizontalScroll(filterScroll)
                .padding(start=Paper.gutter,end=32.dp,top=4.dp,bottom=4.dp),
                horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Chip("★",region=="收藏",accent=Paper.brass,textColor=if(region=="收藏")Paper.onAction else Paper.brass,
                    modifier=Modifier.semantics{contentDescription="收藏"}){
                    region=if(region=="收藏")"全部" else "收藏";focus.clearFocus()
                }
                listOf("全部","3D 动画","胸","背","肩","腿","臀","手臂","核心").forEach { label->
                    Chip(label,region==label){region=label;focus.clearFocus()}
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).width(28.dp).height(48.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent,Paper.canvas))))
        }
        Rule(true)
        LazyColumn(state=scroll,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(start=Paper.gutter,end=Paper.gutter,bottom=28.dp)) {
            if(plain) item(key="recent") {
                if(recent.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=4.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text("最近",style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(end=4.dp))
                        recent.forEach { fig->
                            catalog.exercises.find { it.fig==fig }?.let { e->Chip(e.zh){visit(e)} }
                        }
                    }
                    Rule()
                }
            }
            if(query.trim() in listOf("二头","二头肌"))item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=4.dp),
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Chip("手臂 · 肱二头肌",true){ query="肱二头肌";region="全部" }
                    Chip("腿后 · 股二头肌"){ query="股二头肌";region="全部" }
                }
            }
            if(results.isEmpty()) item {
                Column(Modifier.padding(top=28.dp)){
                    Text(when {
                        region=="收藏" && favorites.isEmpty()->"暂无收藏动作"
                        region!="全部" && all.isNotEmpty()->"当前筛选下无匹配动作"
                        else->"没有匹配的动作"
                    },style=Paper.label,color=Paper.muted)
                    Spacer(Modifier.height(10.dp))
                    if(region!="全部")OutlineAction("在全部部位搜索",true){region="全部"}
                    else OutlineAction("清空筛选",true){query=""}
                }
            }
            items(ordinary,key={it.exercise.fig}) { hit->
                ResultRow(hit,catalog.nodes.getValue("Male"),hit.exercise.fig in favorites){visit(hit.exercise,hit.cue)}
            }
            if(risks.isNotEmpty()){
                item(key="caution"){
                    Row(Modifier.fillMaxWidth().clickable {expanded=!expanded}.heightIn(min=52.dp),
                        verticalAlignment=Alignment.CenterVertically){
                        Text((if(ordinary.isEmpty())"仅可能代偿" else "可能代偿")+" · ${risks.size} 个动作",
                            style=Paper.label,color=Paper.warning)
                        Spacer(Modifier.weight(1f))
                        Text(if(expanded)"收起" else "展开对照",style=Paper.actionLabel.copy(fontSize=13.sp),color=Paper.ink)
                    }
                    Rule()
                }
                if(expanded)items(risks,key={it.exercise.fig}) { hit->
                    ResultRow(hit,catalog.nodes.getValue("Male"),hit.exercise.fig in favorites){
                        visit(hit.exercise,hit.cue ?: hit.exercise.guides.indexOfFirst {it.compare})
                    }
                }
            }
        }
    }
}

@Composable private fun ResultRow(hit:Hit,nodes:Map<Int,Node>,favorite:Boolean,onOpen:()->Unit) {
    val e=hit.exercise
    val prime=nodes.summary(e.roles.getValue("Male").prime)
    val sub=hit.cue?.let { e.guides[it].label+" · "+e.joint }
        ?: if(hit.kind in listOf(Match.ASSIST,Match.STABLE,Match.RISK)) hit.kind.label+" · "+prime else prime
    Row(Modifier.fillMaxWidth().clickable(onClick=onOpen).padding(vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        val darkDim=remember{
            ColorFilter.colorMatrix(ColorMatrix().apply{
                setToScale(0.76f,0.73f,0.70f,1f)
            })
        }
        Box(Modifier.size(74.dp).clip(Paper.corner),
            contentAlignment=Alignment.Center){
            Image(painterResource(e.plate()),null,Modifier.fillMaxSize(),
                contentScale=androidx.compose.ui.layout.ContentScale.Fit,
                colorFilter=if(Paper.dark)darkDim else null)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.zh,style=Paper.title.copy(fontSize=18.sp),maxLines=1,overflow=TextOverflow.Ellipsis)
            Row(Modifier.padding(top=4.dp),verticalAlignment=Alignment.CenterVertically){
                Text(sub,style=Paper.caption.copy(fontSize=13.sp),
                    color=if(hit.kind==Match.RISK)Paper.warning else Paper.muted,
                    maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                Text(" · ${e.equipment}",style=Paper.caption.copy(fontSize=12.5.sp),color=Paper.tertiary,maxLines=1)
            }
        }
        Spacer(Modifier.width(10.dp))
        if(favorite)Text("★",color=Paper.brass,style=Paper.label,modifier=Modifier.semantics{contentDescription="已收藏"})
        else Canvas(Modifier.size(10.dp)) {
            val mid=Offset(size.width*.7f,center.y)
            drawLine(Paper.tick,Offset(size.width*.2f,0f),mid,1.dp.toPx())
            drawLine(Paper.tick,mid,Offset(size.width*.2f,size.height),1.dp.toPx())
        }
    }
    Rule()
}
