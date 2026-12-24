package com.zane.workout.coredesignsystem

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*

private data class VesaliusPalette(
    val dark:Boolean,
    val canvas:Color,
    val elevated:Color,
    val inset:Color,
    val ink:Color,
    val muted:Color,
    val tertiary:Color,
    val tick:Color,
    val rule:Color,
    val strong:Color,
    val prime:Color,
    val primeInk:Color,
    val assist:Color,
    val assistInk:Color,
    val steady:Color,
    val steadyInk:Color,
    val action:Color,
    val onAction:Color,
    val brass:Color,
    val positive:Color,
    val warning:Color,
    val warnFill:Color,
    val tint:Color,
    val body:Color,
    val bone:Color,
    val stageCenter:Color,
    val stageEdge:Color,
    val gridLine:Color
)

private val VesaliusLight = VesaliusPalette(
    dark = false,
    canvas = Color(0xFFEFEAE0),
    elevated = Color(0xFFFBF8F3),
    inset = Color(0xFFE4DDD0),
    ink = Color(0xFF1B1916),
    muted = Color(0xFF585146),
    tertiary = Color(0xFF635B50),
    tick = Color(0xFF9E9587),
    rule = Color(0xFFD6CEC0),
    strong = Color(0xFFB5AB99),
    prime = Color(0xFFB03A2D),
    primeInk = Color(0xFF922B22),
    assist = Color(0xFFC07A28),
    assistInk = Color(0xFF845011),
    steady = Color(0xFF3A6E72),
    steadyInk = Color(0xFF235A5E),
    action = Color(0xFF1B1916),
    onAction = Color(0xFFFBF8F3),
    brass = Color(0xFF805D24),
    positive = Color(0xFF2B6251),
    warning = Color(0xFFB03A2D),
    warnFill = Color(0xFFF4E6E3),
    tint = Color(0xFFE7ECE7),
    body = Color(0xFFD4CAB6),
    bone = Color(0xFF665B4C),
    stageCenter = Color(0xFFEAE4D8),
    stageEdge = Color(0xFFD2C9B7),
    gridLine = Color(0xFF585146).copy(alpha = 0.075f)
)

private val VesaliusDark = VesaliusPalette(
    dark = true,
    canvas = Color(0xFF141311),
    elevated = Color(0xFF211E1A),
    inset = Color(0xFF2B2722),
    ink = Color(0xFFF0EAE0),
    muted = Color(0xFFBBB2A2),
    tertiary = Color(0xFFA29889),
    tick = Color(0xFF7E7568),
    rule = Color(0xFF2F2B25),
    strong = Color(0xFF4A443B),
    prime = Color(0xFFD95F50),
    primeInk = Color(0xFFE47A6C),
    assist = Color(0xFFE0A458),
    assistInk = Color(0xFFE5B472),
    steady = Color(0xFF3D787C),
    steadyInk = Color(0xFF5A9E9D),
    action = Color(0xFFEAE3D6),
    onAction = Color(0xFF141311),
    brass = Color(0xFFC49B56),
    positive = Color(0xFF6BA892),
    warning = Color(0xFFD95F50),
    warnFill = Color(0xFF2F1D1B),
    tint = Color(0xFF1E2B26),
    body = Color(0xFF6D6559),
    bone = Color(0xFFC8BFA8),
    stageCenter = Color(0xFF26231E),
    stageEdge = Color(0xFF11100E),
    gridLine = Color(0xFFF0EAE0).copy(alpha = 0.045f)
)

object Paper {
    private var current by mutableStateOf(VesaliusLight)
    fun useDark(enabled:Boolean){ current = if(enabled) VesaliusDark else VesaliusLight }
    val dark get() = current.dark

    val canvas get() = current.canvas
    val elevated get() = current.elevated
    val inset get() = current.inset
    val ink get() = current.ink
    val muted get() = current.muted
    val tertiary get() = current.tertiary
    val tick get() = current.tick
    val rule get() = current.rule
    val strong get() = current.strong
    val prime get() = current.prime
    val primeInk get() = current.primeInk
    val assist get() = current.assist
    val assistInk get() = current.assistInk
    val steady get() = current.steady
    val steadyInk get() = current.steadyInk
    val action get() = current.action
    val onAction get() = current.onAction
    val brass get() = current.brass
    val positive get() = current.positive
    val warning get() = current.warning
    val warnFill get() = current.warnFill
    val tint get() = current.tint
    val body get() = current.body
    val bone get() = current.bone
    val stageCenter get() = current.stageCenter
    val stageEdge get() = current.stageEdge
    val gridLine get() = current.gridLine

    val corner = RoundedCornerShape(4.dp)
    val card = RoundedCornerShape(5.dp)
    val gutter = 20.dp

    val serif = FontFamily(
        Font(R.font.notoserifsc, FontWeight.Medium),
        Font(R.font.notoserifsc_bold, FontWeight.Bold)
    )
    val sans = FontFamily(
        Font(R.font.notosanssc, FontWeight.Normal),
        Font(R.font.notosanssc_semibold, FontWeight.SemiBold)
    )
    val latin = FontFamily(Font(R.font.cormorantgaramond, FontWeight.Medium))
    val mono = FontFamily(
        Font(R.font.jetbrainsmono, FontWeight.Normal),
        Font(R.font.jetbrainsmono_semibold, FontWeight.SemiBold)
    )

    val heroStat = TextStyle(fontFamily=mono,fontWeight=FontWeight.SemiBold,fontFeatureSettings="tnum",
        fontSize=34.sp,lineHeight=38.sp,letterSpacing=(-0.03).em)
    val number = TextStyle(fontFamily=mono,fontWeight=FontWeight.Normal,fontFeatureSettings="tnum",fontSize=12.sp)
    val micro = TextStyle(fontFamily=mono,fontWeight=FontWeight.Normal,fontFeatureSettings="tnum",
        fontSize=11.sp,lineHeight=14.sp,letterSpacing=0.08.em)
    val display = TextStyle(fontFamily=serif,fontWeight=FontWeight.Bold,
        fontSize=27.sp,lineHeight=33.sp,letterSpacing=(-0.02).em)
    val title = TextStyle(fontFamily=serif,fontWeight=FontWeight.SemiBold,
        fontSize=20.sp,lineHeight=26.sp,letterSpacing=(-0.01).em)
    val subtitle = TextStyle(fontFamily=serif,fontWeight=FontWeight.Medium,fontSize=17.sp,lineHeight=23.sp)
    val label = TextStyle(fontFamily=sans,fontWeight=FontWeight.Normal,fontSize=14.sp,lineHeight=20.sp)
    val actionLabel = TextStyle(fontFamily=sans,fontWeight=FontWeight.SemiBold,
        fontSize=13.sp,lineHeight=18.sp,letterSpacing=0.02.em)
    val caption = TextStyle(fontFamily=sans,fontWeight=FontWeight.Normal,fontSize=12.sp,lineHeight=16.sp)
}
val LocalPlate = staticCompositionLocalOf<(String) -> Int> { { 0 } }

@Composable fun VesaliusTheme(content:@Composable ()->Unit) {
    val scheme = if(Paper.dark) darkColorScheme(
        primary=Paper.action,onPrimary=Paper.onAction,background=Paper.canvas,
        onBackground=Paper.ink,surface=Paper.elevated,onSurface=Paper.ink,outline=Paper.strong,
        onSurfaceVariant=Paper.muted,surfaceVariant=Paper.inset,secondaryContainer=Paper.tint,error=Paper.warning
    ) else lightColorScheme(
        primary=Paper.action,onPrimary=Paper.onAction,background=Paper.canvas,
        onBackground=Paper.ink,surface=Paper.elevated,onSurface=Paper.ink,outline=Paper.strong,
        onSurfaceVariant=Paper.muted,surfaceVariant=Paper.inset,secondaryContainer=Paper.tint,error=Paper.warning
    )
    MaterialTheme(colorScheme=scheme,typography=Typography(bodyLarge=Paper.label.copy(fontSize=15.sp,lineHeight=23.sp),
        bodyMedium=Paper.label,bodySmall=Paper.caption,titleLarge=Paper.title)) {
        CompositionLocalProvider(LocalContentColor provides Paper.ink,content=content)
    }
}
@Composable fun Rule(strong:Boolean=false) = HorizontalDivider(thickness=1.dp,color=if(strong) Paper.strong else Paper.rule)

@Composable fun VerticalRule(height:Dp=28.dp, strong:Boolean=false) =
    Box(Modifier.width(1.dp).height(height).background(if(strong) Paper.strong else Paper.rule))

@Composable fun PrimaryAction(text:String, modifier:Modifier=Modifier, ink:Boolean=false, enabled:Boolean=true, onClick:()->Unit) {
    val bg = if(ink) Paper.ink else Paper.action
    val fg = if(ink) Paper.onAction else Paper.onAction
    Box(modifier.heightIn(min=48.dp).clip(Paper.corner)
        .background(if(enabled) bg else Paper.inset)
        .clickable(enabled=enabled, onClick=onClick)
        .padding(horizontal=18.dp, vertical=12.dp),
        contentAlignment=Alignment.Center) {
        Text(text, style=Paper.actionLabel, color=if(enabled) fg else Paper.muted, maxLines=1)
    }
}

@Composable fun OutlineAction(
    text:String, selected:Boolean=false, modifier:Modifier=Modifier,
    activeColor:Color=Paper.action, minWidth:Dp=0.dp, fillWidth:Boolean=false,
    visualHeight:Dp?=null, onClick:()->Unit
) {
    val selectedFg = if(activeColor==Paper.action) Paper.onAction else Color(0xFFFBF8F3)
    val boxHeight = visualHeight ?: if(fillWidth) 42.dp else 34.dp
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=Alignment.Center) {
        Box((if(fillWidth) Modifier.fillMaxWidth().height(boxHeight) else Modifier.widthIn(min=minWidth).height(boxHeight))
            .clip(Paper.corner)
            .background(if(selected) activeColor else Paper.elevated)
            .border(1.dp, if(selected) activeColor else Paper.strong, Paper.corner)
            .padding(horizontal=11.dp),
            contentAlignment=Alignment.Center) {
            Text(text, style=Paper.actionLabel.copy(fontSize=12.5.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal),
                color=if(selected) selectedFg else Paper.ink, maxLines=1)
        }
    }
}

@Composable fun QuietAction(
    text:String, color:Color=Paper.muted, align:Alignment=Alignment.CenterStart,
    modifier:Modifier=Modifier, onClick:()->Unit
) {
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=align) {
        Text(text, style=Paper.label.copy(fontSize=13.sp), color=color, maxLines=1)
    }
}

@Composable fun AiBadge(text:String="AI 纠偏", outlined:Boolean=false, minWidth:Dp=0.dp, modifier:Modifier=Modifier, onClick:()->Unit) {
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=Alignment.Center) {
        Row(Modifier.widthIn(min=minWidth).height(34.dp).clip(Paper.corner)
            .background(if(outlined) Paper.elevated else Paper.action)
            .border(1.dp, if(outlined) Paper.strong else Color.Transparent, Paper.corner)
            .padding(horizontal=10.dp), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.Center) {
            Box(Modifier.size(5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.brass))
            Spacer(Modifier.width(6.dp))
            Text(text, style=Paper.actionLabel.copy(fontSize=12.sp),
                color=if(outlined) Paper.ink else Paper.onAction, maxLines=1)
        }
    }
}

@Composable fun Chip(
    text:String, selected:Boolean=false, modifier:Modifier=Modifier,
    accent:Color=Paper.action, outline:Color=Paper.rule, textColor:Color=Paper.muted, onClick:()->Unit
) {
    val selectedFg = if(accent==Paper.action) Paper.onAction else Color(0xFFFBF8F3)
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=Alignment.Center) {
        Box(Modifier.height(32.dp).clip(Paper.corner)
            .background(if(selected) accent else Color.Transparent)
            .border(1.dp, if(selected) accent else outline, Paper.corner)
            .padding(horizontal=11.dp),
            contentAlignment=Alignment.Center) {
            Text(text, style=Paper.caption.copy(fontSize=13.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal),
                color=if(selected) selectedFg else textColor, maxLines=1)
        }
    }
}

@Composable fun Stamp(text:String, selected:Boolean=false, modifier:Modifier=Modifier, onClick:()->Unit) {
    Box(modifier.heightIn(min=48.dp).widthIn(min=44.dp).clip(Paper.corner).clickable(onClick=onClick),
        contentAlignment=Alignment.Center) {
        Text(text,Modifier.clip(Paper.corner).background(if(selected) Paper.action else Color.Transparent)
            .padding(horizontal=10.dp,vertical=6.dp),
            style=Paper.caption.copy(fontSize=13.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal),
            color=if(selected) Paper.onAction else Paper.muted,maxLines=1)
    }
}
fun Modifier.graphPaper() = background(Paper.canvas).drawBehind {
    drawRect(Brush.radialGradient(listOf(Paper.stageCenter,Paper.stageEdge),radius=size.maxDimension*.68f))
    val pitch=26.dp.toPx()
    val color=Paper.gridLine
    var x=center.x%pitch
    while(x<size.width){drawLine(color,Offset(x,0f),Offset(x,size.height),1.dp.toPx());x+=pitch}
    var y=center.y%pitch
    while(y<size.height){drawLine(color,Offset(0f,y),Offset(size.width,y),1.dp.toPx());y+=pitch}
}
