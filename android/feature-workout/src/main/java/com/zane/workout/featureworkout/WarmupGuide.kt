package com.zane.workout.featureworkout

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zane.workout.coredatabase.Exercise
import com.zane.workout.coredesignsystem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun ColumnScope.WarmupGuide(e:Exercise,sex:String,view:()->Unit,add:()->Unit){
    val assets=LocalContext.current.assets
    val poses by produceState<ImageBitmap?>(null,e.fig,sex){
        value=withContext(Dispatchers.IO){
            runCatching{assets.open("warmup/$sex/${e.fig}.webp").use{BitmapFactory.decodeStream(it)?.asImageBitmap()}}.getOrNull()
        }
    }
    Text(e.zh+" · 热身",style=Paper.title)
    Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())){
        Text("刚开始训练时，先快走或原地踏步 5–10 分钟。",style=Paper.label,
            modifier=Modifier.padding(vertical=12.dp))
        Rule()
        Text("轻量预演",style=Paper.subtitle,modifier=Modifier.padding(top=12.dp))
        Text(e.lesson.warmup+"。",style=Paper.label,modifier=Modifier.padding(vertical=8.dp))
        poses?.let{image->
            Image(image,e.zh+"起点和发力位，红色为主练肌群",Modifier.fillMaxWidth().aspectRatio(800f/332))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround){
                for(label in listOf("起点","发力位"))Text(label,style=Paper.caption,color=Paper.muted)
            }
            Text("图示为正式动作轨迹，热身时用轻阻力或徒手模仿。",style=Paper.caption,color=Paper.muted,
                modifier=Modifier.padding(vertical=8.dp))
        }
        Rule()
        Text("过渡到正式组",style=Paper.subtitle,modifier=Modifier.padding(top=12.dp))
        Text("先轻松做几次，${e.verified[2]}。能平稳控制再逐步增加阻力，热身不用做到力竭。",style=Paper.label,
            modifier=Modifier.padding(vertical=8.dp))
        Text("出现疼痛或麻木请立即停练，咨询运动医学医生或物理治疗师。",style=Paper.caption,color=Paper.warning)
        Text("W 热身组单独记录，不计入正式组或容量。徒手填 0 kg。",style=Paper.caption,color=Paper.muted,
            modifier=Modifier.padding(vertical=12.dp))
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        OutlineAction("看 3D 要点",modifier=Modifier.weight(1f),fillWidth=true,onClick=view)
        PrimaryAction("＋ 加热身组",Modifier.weight(1f),onClick=add)
    }
}
