package com.zane.workout.featureatlas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zane.workout.coredesignsystem.*
import com.zane.workout.coredatabase.*

@Composable internal fun BookRows(e:Exercise){
    var expand by remember {mutableStateOf(false)}
    QuietAction(if(expand)"收起" else "关节活动表 ›",color=Paper.ink){expand=!expand}
    if(expand){
        Text("《推拿按摩的解剖学基础》附录 · 单关节功能对照",style=Paper.caption,color=Paper.muted)
        e.proofs.forEach{
            Text("p."+it.page+"  ·  "+it.key,style=Paper.caption.copy(fontWeight=FontWeight.SemiBold),color=Paper.brass,
                modifier=Modifier.padding(top=10.dp))
            Text(it.excerpt,style=Paper.caption.copy(fontSize=13.sp,lineHeight=19.sp),modifier=Modifier.padding(top=2.dp))
        }
    }
}