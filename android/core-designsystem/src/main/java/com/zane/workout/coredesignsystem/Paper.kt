package com.zane.workout.coredesignsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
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
    val chartLine:Color,
    val warning:Color,
    val warnFill:Color,
    val tint:Color,
    val body:Color,
    val bone:Color,
    val stageCenter:Color,
    val stageEdge:Color,
    val gridLine:Color,
    val shadow:Color
)

private val VesaliusLight = VesaliusPalette(
    dark = false,
    canvas = Color(0xFFFAF7EE),
    elevated = Color(0xFFFFFFFF),
    inset = Color(0xFFF2EFE4),
    ink = Color(0xFF181816),
    muted = Color(0xFF6E6A61),
    tertiary = Color(0xFF8C877C),
    tick = Color(0xFFACA79C),
    rule = Color(0xFFEBE7DC),
    strong = Color(0xFFDDD8CB),
    prime = Color(0xFFD1433A),
    primeInk = Color(0xFFB5322A),
    assist = Color(0xFFCC822A),
    assistInk = Color(0xFF9A5F16),
    steady = Color(0xFF1F7A70),
    steadyInk = Color(0xFF165F57),
    action = Color(0xFF181816),
    onAction = Color(0xFFFFFFFF),
    brass = Color(0xFFB87922),
    positive = Color(0xFF0B755A),
    chartLine = Color(0xFF10C89B),
    warning = Color(0xFFD1433A),
    warnFill = Color(0xFFFBECEB),
    tint = Color(0xFFE6F6F0),
    body = Color(0xFFD7D1C3),
    bone = Color(0xFF6B6559),
    stageCenter = Color(0xFFF8F5EC),
    stageEdge = Color(0xFFEAE5D7),
    gridLine = Color(0xFF6E6A61).copy(alpha = 0.055f),
    shadow = Color(0xFF181816).copy(alpha = 0.07f)
)

private val VesaliusDark = VesaliusPalette(
    dark = true,
    canvas = Color(0xFF131312),
    elevated = Color(0xFF1E1E1C),
    inset = Color(0xFF282724),
    ink = Color(0xFFF5F2EA),
    muted = Color(0xFFA5A095),
    tertiary = Color(0xFF8A857B),
    tick = Color(0xFF6E6A61),
    rule = Color(0xFF2C2B27),
    strong = Color(0xFF3F3D38),
    prime = Color(0xFFE0635A),
    primeInk = Color(0xFFEC847C),
    assist = Color(0xFFE0A254),
    assistInk = Color(0xFFE8B674),
    steady = Color(0xFF3DA69B),
    steadyInk = Color(0xFF62C2B8),
    action = Color(0xFFF5F2EA),
    onAction = Color(0xFF131312),
    brass = Color(0xFFD9A354),
    positive = Color(0xFF28C79B),
    chartLine = Color(0xFF20DFAD),
    warning = Color(0xFFE0635A),
    warnFill = Color(0xFF2D1C1B),
    tint = Color(0xFF182A24),
    body = Color(0xFF6D675D),
    bone = Color(0xFFC8C0AE),
    stageCenter = Color(0xFF21201D),
    stageEdge = Color(0xFF121210),
    gridLine = Color(0xFFF5F2EA).copy(alpha = 0.045f),
    shadow = Color.Transparent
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
    val chartLine get() = current.chartLine
    val warning get() = current.warning
    val warnFill get() = current.warnFill
    val tint get() = current.tint
    val body get() = current.body
    val bone get() = current.bone
    val stageCenter get() = current.stageCenter
    val stageEdge get() = current.stageEdge
    val gridLine get() = current.gridLine
    val shadow get() = current.shadow

    val corner = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(20.dp)
    val pill = CircleShape
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val gutter = 20.dp

    val serif = FontFamily(
        Font(R.font.notoserifsc, FontWeight.Medium),
        Font(R.font.notoserifsc_bold, FontWeight.Bold)
    )
    val sans = FontFamily(
        Font(R.font.notosanssc, FontWeight.Normal),
        Font(R.font.notosanssc_semibold, FontWeight.SemiBold),
        Font(R.font.notosanssc_bold, FontWeight.Bold)
    )
    val latin = FontFamily(Font(R.font.cormorantgaramond, FontWeight.Medium))
    val mono = FontFamily(
        Font(R.font.jetbrainsmono, FontWeight.Normal),
        Font(R.font.jetbrainsmono_semibold, FontWeight.SemiBold)
    )

    val heroStat = TextStyle(fontFamily=mono,fontWeight=FontWeight.SemiBold,fontFeatureSettings="tnum",
        fontSize=36.sp,lineHeight=40.sp,letterSpacing=(-0.03).em)
    val number = TextStyle(fontFamily=mono,fontWeight=FontWeight.Normal,fontFeatureSettings="tnum",fontSize=13.sp)
    val micro = TextStyle(fontFamily=mono,fontWeight=FontWeight.Normal,fontFeatureSettings="tnum",
        fontSize=11.sp,lineHeight=14.sp,letterSpacing=0.06.em)
    val eyebrow = TextStyle(fontFamily=sans,fontWeight=FontWeight.SemiBold,
        fontSize=11.5.sp,lineHeight=15.sp,letterSpacing=0.08.em)
    val display = TextStyle(fontFamily=sans,fontWeight=FontWeight.Bold,
        fontSize=26.sp,lineHeight=32.sp,letterSpacing=(-0.02).em)
    val title = TextStyle(fontFamily=sans,fontWeight=FontWeight.SemiBold,
        fontSize=19.sp,lineHeight=25.sp,letterSpacing=(-0.01).em)
    val subtitle = TextStyle(fontFamily=sans,fontWeight=FontWeight.SemiBold,
        fontSize=15.5.sp,lineHeight=21.sp)
    val label = TextStyle(fontFamily=sans,fontWeight=FontWeight.Normal,
        fontSize=14.5.sp,lineHeight=21.sp)
    val actionLabel = TextStyle(fontFamily=sans,fontWeight=FontWeight.SemiBold,
        fontSize=14.sp,lineHeight=18.sp,letterSpacing=0.01.em)
    val caption = TextStyle(fontFamily=sans,fontWeight=FontWeight.Normal,
        fontSize=12.5.sp,lineHeight=17.sp)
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
    MaterialTheme(
        colorScheme=scheme,
        typography=Typography(
            bodyLarge=Paper.label.copy(fontSize=15.sp,lineHeight=23.sp),
            bodyMedium=Paper.label,
            bodySmall=Paper.caption,
            titleLarge=Paper.title
        )
    ) {
        CompositionLocalProvider(LocalContentColor provides Paper.ink, content=content)
    }
}

@Composable fun StudioCard(
    modifier:Modifier=Modifier,
    shape:Shape=Paper.card,
    containerColor:Color=Paper.elevated,
    contentPadding:PaddingValues=PaddingValues(18.dp),
    elevation:Dp=if(Paper.dark) 0.dp else 10.dp,
    onClick:(()->Unit)?=null,
    content:@Composable ColumnScope.()->Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if(onClick != null && pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh),
        label = "card_press"
    )
    val base = modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .shadow(elevation=elevation, shape=shape, ambientColor=Paper.shadow, spotColor=Paper.shadow)
        .clip(shape)
        .background(containerColor)
    val interactive = if(onClick!=null) {
        base.clickable(interactionSource=interaction, indication=LocalIndication.current, onClick=onClick)
    } else base
    Column(interactive.padding(contentPadding), content=content)
}

@Composable fun BackButton(
    onClick:()->Unit,
    modifier:Modifier=Modifier,
    contentDescription:String="返回",
    containerColor:Color=Paper.elevated
) {
    CircleIconButton(
        contentDescription=contentDescription,
        modifier=modifier,
        containerColor=containerColor,
        onClick=onClick
    ) {
        Canvas(Modifier.size(16.dp)) {
            val sw = 2.dp.toPx()
            drawLine(Paper.ink, Offset(size.width * .65f, size.height * .18f), Offset(size.width * .28f, center.y), sw, StrokeCap.Round)
            drawLine(Paper.ink, Offset(size.width * .28f, center.y), Offset(size.width * .65f, size.height * .82f), sw, StrokeCap.Round)
        }
    }
}

@Composable fun CompactToggle(
    checked:Boolean,
    onCheckedChange:(Boolean)->Unit,
    modifier:Modifier=Modifier,
    enabled:Boolean=true,
    contentDescription:String=""
) {
    val trackColor by animateColorAsState(
        targetValue = if(checked) Paper.positive else Paper.strong,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "toggle_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if(checked) 18.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
        label = "toggle_thumb"
    )
    Box(
        modifier
            .heightIn(min=40.dp)
            .clip(Paper.pill)
            .clickable(enabled=enabled) { onCheckedChange(!checked) }
            .then(
                if(contentDescription.isNotEmpty()) Modifier.semantics {
                    this.contentDescription = contentDescription
                    role = Role.Switch
                } else Modifier
            ),
        contentAlignment=Alignment.Center
    ) {
        Box(
            Modifier.size(width=44.dp, height=26.dp)
                .clip(Paper.pill)
                .background(trackColor)
                .padding(3.dp)
        ) {
            Box(
                Modifier.offset(x=thumbOffset)
                    .size(20.dp)
                    .shadow(if(Paper.dark) 0.dp else 3.dp, CircleShape, ambientColor=Paper.shadow, spotColor=Paper.shadow)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable fun CircleIconButton(
    contentDescription:String,
    modifier:Modifier=Modifier,
    size:Dp=40.dp,
    containerColor:Color=Paper.inset,
    enabled:Boolean=true,
    onClick:()->Unit,
    content:@Composable BoxScope.()->Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if(pressed && enabled) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh),
        label = "circle_press"
    )
    Box(
        modifier.sizeIn(minWidth=48.dp, minHeight=48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(Paper.pill)
            .clickable(enabled=enabled, interactionSource=interaction, indication=LocalIndication.current, onClick=onClick)
            .semantics{ this.contentDescription = contentDescription },
        contentAlignment=Alignment.Center
    ) {
        Box(
            Modifier.size(size)
                .shadow(
                    elevation=if(containerColor==Paper.elevated && !Paper.dark) 6.dp else 0.dp,
                    shape=Paper.pill,
                    ambientColor=Paper.shadow,
                    spotColor=Paper.shadow
                )
                .clip(Paper.pill)
                .background(containerColor),
            contentAlignment=Alignment.Center,
            content=content
        )
    }
}

@Composable fun SegmentedPill(
    options:List<String>,
    selectedIndex:Int,
    onSelect:(Int)->Unit,
    modifier:Modifier=Modifier,
    compact:Boolean=false
) {
    if(options.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val trackHeight = if(compact) 36.dp else 44.dp
    val innerHeight = trackHeight - 8.dp
    if(!compact) {
        BoxWithConstraints(
            modifier.height(trackHeight)
                .clip(Paper.pill)
                .background(Paper.inset)
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / options.size
            val thumbOffset by animateDpAsState(
                targetValue = slotWidth * safeIndex,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
                label = "seg_thumb"
            )
            Box(
                Modifier.offset(x=thumbOffset)
                    .width(slotWidth)
                    .height(innerHeight)
                    .shadow(
                        elevation=if(Paper.dark) 0.dp else 6.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    )
                    .clip(Paper.pill)
                    .background(Paper.elevated)
            )
            Row(Modifier.fillMaxSize(), verticalAlignment=Alignment.CenterVertically) {
                options.forEachIndexed { idx, label ->
                    val selected = idx == safeIndex
                    Box(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .clip(Paper.pill)
                            .clickable { onSelect(idx) }
                            .padding(horizontal=8.dp),
                        contentAlignment=Alignment.Center
                    ) {
                        Text(
                            label,
                            style=Paper.caption.copy(
                                fontSize=13.5.sp,
                                fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color=if(selected) Paper.ink else Paper.muted,
                            maxLines=1
                        )
                    }
                }
            }
        }
    } else {
        val density = LocalDensity.current
        val bounds = remember(options) { mutableStateMapOf<Int, Pair<Dp, Dp>>() }
        val activeBounds = bounds[safeIndex]
        val thumbOffset by animateDpAsState(
            targetValue = activeBounds?.first ?: 0.dp,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
            label = "seg_compact_x"
        )
        val thumbWidth by animateDpAsState(
            targetValue = activeBounds?.second ?: 0.dp,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
            label = "seg_compact_w"
        )
        Box(
            modifier.height(trackHeight)
                .clip(Paper.pill)
                .background(Paper.inset)
                .padding(4.dp)
        ) {
            if(activeBounds != null && thumbWidth > 0.dp) {
                Box(
                    Modifier.offset(x=thumbOffset)
                        .width(thumbWidth)
                        .height(innerHeight)
                        .shadow(
                            elevation=if(Paper.dark) 0.dp else 6.dp,
                            shape=Paper.pill,
                            ambientColor=Paper.shadow,
                            spotColor=Paper.shadow
                        )
                        .clip(Paper.pill)
                        .background(Paper.elevated)
                )
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                options.forEachIndexed { idx, label ->
                    val selected = idx == safeIndex
                    Box(
                        Modifier.height(innerHeight)
                            .onGloballyPositioned { coords ->
                                with(density) {
                                    bounds[idx] = coords.positionInParent().x.toDp() to coords.size.width.toDp()
                                }
                            }
                            .clip(Paper.pill)
                            .background(if(selected && activeBounds == null) Paper.elevated else Color.Transparent)
                            .clickable { onSelect(idx) }
                            .padding(horizontal=14.dp),
                        contentAlignment=Alignment.Center
                    ) {
                        Text(
                            label,
                            style=Paper.caption.copy(
                                fontSize=12.5.sp,
                                fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color=if(selected) Paper.ink else Paper.muted,
                            maxLines=1
                        )
                    }
                }
            }
        }
    }
}

@Composable fun SectionEyebrow(
    title:String,
    trailing:String?=null,
    modifier:Modifier=Modifier
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.SpaceBetween
    ) {
        Text(title, style=Paper.eyebrow, color=Paper.tertiary, maxLines=1)
        if(trailing!=null) {
            Text(trailing, style=Paper.micro, color=Paper.muted, maxLines=1)
        }
    }
}

@Composable fun Rule(strong:Boolean=false) =
    HorizontalDivider(thickness=0.75.dp, color=if(strong) Paper.strong else Paper.rule)

@Composable fun VerticalRule(height:Dp=24.dp, strong:Boolean=false) =
    Box(Modifier.width(0.75.dp).height(height).background(if(strong) Paper.strong else Paper.rule))

@Composable fun PrimaryAction(
    text:String,
    modifier:Modifier=Modifier,
    ink:Boolean=false,
    enabled:Boolean=true,
    onClick:()->Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if(pressed && enabled) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh),
        label = "primary_press"
    )
    val bg = if(ink) Paper.ink else Paper.action
    val fg = Paper.onAction
    Box(
        modifier.heightIn(min=52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(
                if(enabled && !Paper.dark) Modifier.shadow(
                    elevation=8.dp,
                    shape=Paper.pill,
                    ambientColor=Paper.shadow,
                    spotColor=Paper.shadow
                ) else Modifier
            )
            .clip(Paper.pill)
            .background(if(enabled) bg else Paper.inset)
            .clickable(enabled=enabled, interactionSource=interaction, indication=LocalIndication.current, onClick=onClick)
            .padding(horizontal=22.dp, vertical=14.dp),
        contentAlignment=Alignment.Center
    ) {
        Text(text, style=Paper.actionLabel, color=if(enabled) fg else Paper.tick, maxLines=1)
    }
}

@Composable fun OutlineAction(
    text:String,
    selected:Boolean=false,
    modifier:Modifier=Modifier,
    activeColor:Color=Paper.action,
    minWidth:Dp=0.dp,
    fillWidth:Boolean=false,
    visualHeight:Dp?=null,
    onClick:()->Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if(pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh),
        label = "outline_press"
    )
    val selectedFg = if(activeColor==Paper.action) Paper.onAction else Color(0xFFFFFFFF)
    val boxHeight = visualHeight ?: if(fillWidth) 44.dp else 36.dp
    Box(
        modifier.heightIn(min=48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource=interaction, indication=LocalIndication.current, onClick=onClick),
        contentAlignment=Alignment.Center
    ) {
        Box(
            (if(fillWidth) Modifier.fillMaxWidth().height(boxHeight) else Modifier.widthIn(min=minWidth).height(boxHeight))
                .clip(Paper.pill)
                .background(if(selected) activeColor else Paper.inset)
                .padding(horizontal=14.dp),
            contentAlignment=Alignment.Center
        ) {
            Text(
                text,
                style=Paper.actionLabel.copy(
                    fontSize=13.sp,
                    fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color=if(selected) selectedFg else Paper.ink,
                maxLines=1
            )
        }
    }
}

@Composable fun QuietAction(
    text:String,
    color:Color=Paper.muted,
    align:Alignment=Alignment.CenterStart,
    modifier:Modifier=Modifier,
    onClick:()->Unit
) {
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=align) {
        Text(text, style=Paper.label.copy(fontSize=13.5.sp, fontWeight=FontWeight.SemiBold), color=color, maxLines=1)
    }
}

@Composable fun AiBadge(
    text:String="AI 纠偏",
    outlined:Boolean=false,
    minWidth:Dp=0.dp,
    modifier:Modifier=Modifier,
    onClick:()->Unit
) {
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=Alignment.Center) {
        Row(
            Modifier.widthIn(min=minWidth).height(36.dp)
                .then(
                    if(outlined && !Paper.dark) Modifier.shadow(
                        elevation=4.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    ) else Modifier
                )
                .clip(Paper.pill)
                .background(if(outlined) Paper.elevated else Paper.action)
                .padding(horizontal=13.dp),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.Center
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if(outlined) Paper.positive else Paper.chartLine))
            Spacer(Modifier.width(6.dp))
            Text(
                text,
                style=Paper.actionLabel.copy(fontSize=12.5.sp),
                color=if(outlined) Paper.ink else Paper.onAction,
                maxLines=1
            )
        }
    }
}

@Composable fun Chip(
    text:String,
    selected:Boolean=false,
    modifier:Modifier=Modifier,
    accent:Color=Paper.action,
    outline:Color=Paper.rule,
    textColor:Color=Paper.muted,
    onClick:()->Unit
) {
    val selectedFg = if(accent==Paper.action) Paper.onAction else Color(0xFFFFFFFF)
    Box(modifier.heightIn(min=48.dp).clickable(onClick=onClick), contentAlignment=Alignment.Center) {
        Box(
            Modifier.height(34.dp)
                .then(
                    if(!selected && !Paper.dark) Modifier.shadow(
                        elevation=4.dp,
                        shape=Paper.pill,
                        ambientColor=Paper.shadow,
                        spotColor=Paper.shadow
                    ) else Modifier
                )
                .clip(Paper.pill)
                .background(if(selected) accent else Paper.elevated)
                .padding(horizontal=14.dp),
            contentAlignment=Alignment.Center
        ) {
            Text(
                text,
                style=Paper.caption.copy(
                    fontSize=13.sp,
                    fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color=if(selected) selectedFg else textColor,
                maxLines=1
            )
        }
    }
}

@Composable fun Stamp(text:String, selected:Boolean=false, modifier:Modifier=Modifier, onClick:()->Unit) {
    Box(
        modifier.heightIn(min=48.dp).widthIn(min=44.dp).clip(Paper.pill).clickable(onClick=onClick),
        contentAlignment=Alignment.Center
    ) {
        Text(
            text,
            Modifier.clip(Paper.pill)
                .background(if(selected) Paper.action else Paper.inset)
                .padding(horizontal=14.dp, vertical=8.dp),
            style=Paper.caption.copy(
                fontSize=13.sp,
                fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color=if(selected) Paper.onAction else Paper.muted,
            maxLines=1
        )
    }
}

fun Modifier.graphPaper() = background(Paper.canvas).drawBehind {
    drawRect(Brush.radialGradient(listOf(Paper.stageCenter, Paper.stageEdge), radius=size.maxDimension * .68f))
    val pitch = 26.dp.toPx()
    val color = Paper.gridLine
    var x = center.x % pitch
    while(x < size.width) { drawLine(color, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()); x += pitch }
    var y = center.y % pitch
    while(y < size.height) { drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()); y += pitch }
}
