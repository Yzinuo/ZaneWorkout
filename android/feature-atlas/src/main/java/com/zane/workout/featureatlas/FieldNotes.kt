package com.zane.workout.featureatlas

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*

@Composable internal fun NoteEditor(initial:String,hasSaved:Boolean,close:()->Unit,save:(String)->Unit){
    var value by rememberSaveable {mutableStateOf(initial)}
    Dialog(onDismissRequest=close){
        Column(Modifier.fillMaxWidth().background(Paper.elevated,Paper.card)
            .border(1.dp,Paper.strong,Paper.card).verticalScroll(rememberScrollState()).padding(20.dp)){
            if(redFlag(value))SafetyNotice()
            Text("个人口令",style=Paper.title)
            Spacer(Modifier.height(12.dp))
            BasicTextField(value,{value=it.take(64)},modifier=Modifier.fillMaxWidth().background(Paper.inset,Paper.corner)
                .border(1.dp,Paper.rule,Paper.corner).heightIn(min=88.dp).padding(12.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun IssueOptions(guides:List<Cue>,choose:(Int)->Unit,safety:()->Unit){
    FlowRow(Modifier.fillMaxWidth().padding(vertical=4.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
        guides.forEachIndexed { i,guide->
            Chip(guide.label,false){choose(i)}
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
            Row(Modifier.fillMaxWidth().heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.weight(1f).heightIn(min=48.dp).clickable {select(group.first())},contentAlignment=Alignment.CenterStart){
                    Text(zh,style=Paper.label)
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
    Column(Modifier.fillMaxWidth().background(Paper.inset,Paper.corner).border(1.dp,Paper.rule,Paper.corner).padding(12.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(n.zh,style=Paper.subtitle,modifier=Modifier.weight(1f))
            Text("#"+n.id,style=Paper.number,color=Paper.tertiary)
        }
        Text(n.en,fontFamily=Paper.latin,fontSize=17.sp,color=Paper.muted)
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

// Two independent posture diagrams, in schematic coordinates. No inference from single-joint ROM.
@Composable internal fun Postures(fig:String){
    val labels=when(fig){
        "FIG.001"->"坐稳握杆" to "肘向下拉"
        "FIG.002"->"双臂推起" to "控制下放"
        else->"站直持杠" to "屈髋后移"
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().border(1.dp,Paper.rule,Paper.corner).graphPaper(),
        verticalAlignment=Alignment.CenterVertically){
        listOf(labels.first,labels.second).forEachIndexed { index,caption->
            if(index==1)VerticalRule(132.dp)
            Column(Modifier.weight(1f).padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().height(120.dp).semantics{contentDescription=caption}){
                    val ratio=minOf(size.width/152f,size.height/132f)
                    withTransform({
                        translate((size.width-152*ratio)/2,(size.height-132*ratio)/2)
                        scale(ratio,ratio,Offset.Zero)
                    }) { pose(fig,index==1) }
                }
                Text(caption,style=Paper.caption,color=Paper.muted)
            }
        }
    }
}

private fun DrawScope.pose(fig:String,end:Boolean){
    fun line(a:Offset,b:Offset,width:Float=6f,color:Color=Paper.ink)=drawLine(color,a,b,width,StrokeCap.Round)
    fun dot(p:Offset,r:Float=4f,color:Color=Paper.action)=drawCircle(color,r,p)
    fun axis(p:Offset,w:Float){
        line(p-Offset(w,0f),p+Offset(w,0f),3f,Paper.prime)
        for(s in listOf(-1f,1f))line(p+Offset(s*(w-4),-5f),p+Offset(s*(w-4),5f),4f,Paper.prime)
    }
    val rule=Paper.muted
    when(fig){
        "FIG.001"->{
            val bar=Offset(76f,if(end)54f else 10f)
            line(Offset(76f,0f),bar,1.5f,rule)
            line(Offset(49f,99f),Offset(103f,99f),3f,rule)
            line(Offset(76f,99f),Offset(76f,128f),3f,rule)
            dot(Offset(76f,36f),9f,Paper.ink)
            line(Offset(76f,47f),Offset(76f,90f),14f)
            for(s in listOf(-1f,1f)){
                val shoulder=Offset(76+s*14,51f)
                val elbow=Offset(76+s*if(end)25 else 28,if(end)75f else 32f)
                line(Offset(76f,51f),shoulder,10f)
                line(shoulder,elbow);line(elbow,bar+Offset(35*s,0f),5f);dot(elbow)
                val knee=Offset(76+19*s,98f)
                line(Offset(76f,90f),knee,9f);line(knee,Offset(knee.x,124f))
                line(Offset(knee.x,124f),Offset(knee.x+8*s,124f),4f)
            }
            axis(bar,48f)
        }
        "FIG.002"->{
            line(Offset(9f,88f),Offset(102f,88f),4f,rule)
            for(x in listOf(18f,91f))line(Offset(x,88f),Offset(x,125f),3f,rule)
            val shoulder=Offset(41f,76f)
            val elbow=if(end)Offset(54f,93f) else Offset(42f,51f)
            val wrist=if(end)Offset(54f,67f) else Offset(43f,25f)
            dot(Offset(21f,77f),8f,Paper.ink)
            line(Offset(31f,77f),Offset(86f,77f),12f)
            line(Offset(86f,77f),Offset(119f,82f),9f)
            line(Offset(119f,82f),Offset(117f,124f));line(Offset(117f,124f),Offset(132f,124f),5f)
            line(shoulder,elbow,6f,Paper.action);line(elbow,wrist,5f,Paper.action)
            dot(wrist,10f,Paper.prime);dot(wrist,3f,Paper.elevated)
        }
        else->{
            val hip=if(end)Offset(60f,65f) else Offset(70f,64f)
            val shoulder=if(end)Offset(101f,51f) else Offset(76f,21f)
            val knee=if(end)Offset(72f,92f) else Offset(71f,93f)
            val hand=if(end)Offset(84f,93f) else Offset(84f,65f)
            line(hip,knee,9f);line(knee,Offset(69f,123f));line(Offset(69f,123f),Offset(85f,123f),5f)
            line(hip,shoulder,12f)
            dot(if(end)Offset(114f,47f) else Offset(78f,10f),9f,Paper.ink)
            line(shoulder,hand,5f,Paper.action)
            dot(hip,5f)
            dot(hand,12f,Paper.prime);dot(hand,3f,Paper.elevated)
        }
    }
}
