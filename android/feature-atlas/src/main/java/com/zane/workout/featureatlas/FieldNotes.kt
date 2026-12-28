package com.zane.workout.featureatlas

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

@Composable internal fun NoteEditor(initial:String,hasSaved:Boolean,close:()->Unit,save:(String)->Unit){
    var value by rememberSaveable {mutableStateOf(initial)}
    Dialog(onDismissRequest=close){
        StudioCard(modifier=Modifier.fillMaxWidth(), contentPadding=PaddingValues(22.dp)){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())){
                if(redFlag(value))SafetyNotice()
                Text("个人口令",style=Paper.title)
                Spacer(Modifier.height(12.dp))
                BasicTextField(value,{value=it.take(64)},modifier=Modifier.fillMaxWidth()
                    .background(Paper.inset,Paper.corner)
                    .heightIn(min=88.dp).padding(12.dp)
                    .semantics{contentDescription="编辑个人口令"},
                    textStyle=MaterialTheme.typography.bodyLarge.copy(color=Paper.ink),
                    cursorBrush=SolidColor(Paper.action))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    QuietAction("取消",onClick=close)
                    Spacer(Modifier.width(14.dp))
                    QuietAction("清空"){value=""}
                    Spacer(Modifier.weight(1f))
                    if(!redFlag(value) && value.isNotBlank())PrimaryAction("保存"){save(value)}
                    else if(hasSaved && value.isBlank())OutlineAction("删除"){save("")}
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun IssueOptions(guides:List<Fault>,activeIndex:Int?,choose:(Int)->Unit,safety:()->Unit){
    FlowRow(Modifier.fillMaxWidth().padding(vertical=4.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
        guides.forEachIndexed { i,guide->
            Chip(guide.label,i==activeIndex){choose(i)}
        }
        Chip("疼痛或麻木",selected=false,accent=Paper.warning,outline=Paper.warning.copy(alpha=.55f),
            textColor=Paper.warning,modifier=Modifier.semantics {contentDescription="查看停练提示"},onClick=safety)
    }
}

@Composable internal fun MuscleList(nodes:Map<Int,Node>,binding:Binding,marked:Int?,inspecting:Boolean,select:(Int)->Unit){
    if(marked!=null && inspecting) {
        Spacer(Modifier.height(10.dp))
        AnatomyNote(nodes.getValue(marked))
    }
    listOf(Triple("主动肌",binding.prime,Paper.prime),Triple("协同肌",binding.synergist,Paper.assist),
        Triple("稳定肌",binding.stabilizer,Paper.steady)).forEachIndexed { groupIdx,(name,ids,color)->
        val grouped=ids.groupBy{nodes.getValue(it).zh}
        if(grouped.isEmpty())return@forEachIndexed
        Row(Modifier.fillMaxWidth().padding(top=if(groupIdx==0)14.dp else 18.dp,bottom=6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(color))
            Spacer(Modifier.width(7.dp))
            Text(name,style=Paper.caption,color=Paper.muted)
        }
        Rule(true)
        grouped.forEach { (zh,group)->
            val rowSelected=marked!=null && marked in group
            Row(Modifier.fillMaxWidth().heightIn(min=50.dp)
                .background(if(rowSelected)Paper.tint else Color.Transparent),
                verticalAlignment=Alignment.CenterVertically) {
                if(rowSelected)Box(Modifier.width(2.5.dp).height(26.dp).background(color))
                Box(Modifier.weight(1f).heightIn(min=48.dp).clickable {select(group.first())}
                    .padding(start=if(rowSelected)8.dp else 0.dp),contentAlignment=Alignment.CenterStart){
                    Text(zh,style=Paper.label,color=if(rowSelected)Paper.ink else Paper.ink)
                }
                if(group.size==2){
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
                        group.sortedByDescending {nodes.getValue(it).x}.forEachIndexed { i,id->
                            Chip(if(i==0)"左" else "右",marked==id,modifier=Modifier.semantics {
                                contentDescription=zh+if(i==0)"左侧" else "右侧"
                            }){select(id)}
                        }
                    }
                }
            }
            Rule()
        }
    }
}
@Composable private fun AnatomyNote(n:Node){
    Column(Modifier.fillMaxWidth().background(Paper.inset,RoundedCornerShape(14.dp)).padding(14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(n.zh,style=Paper.subtitle,modifier=Modifier.weight(1f))
            Text("#"+n.id,style=Paper.number,color=Paper.tertiary)
        }
        Text(n.en,style=Paper.caption,color=Paper.muted,modifier=Modifier.padding(top=2.dp))
        if(n.origin.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Rule()
            Spacer(Modifier.height(6.dp))
            listOf("起点" to n.origin,"止点" to n.insertion,"功能" to n.function).forEach { (k,v)->
                Row(Modifier.padding(vertical=2.dp),verticalAlignment=Alignment.Top){
                    Text(k,style=Paper.caption,color=Paper.muted,modifier=Modifier.width(38.dp).padding(top=2.dp))
                    Text(v,style=Paper.caption.copy(fontSize=13.sp,lineHeight=18.sp),modifier=Modifier.weight(1f))
                }
            }
        }
    }
}
