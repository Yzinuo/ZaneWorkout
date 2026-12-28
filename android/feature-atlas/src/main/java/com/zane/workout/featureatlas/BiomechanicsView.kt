package com.zane.workout.featureatlas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zane.workout.coreanatomy3d.MuscleActivation
import com.zane.workout.coreanatomy3d.MusclePhase
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.*
import kotlin.math.*

@Composable internal fun BiomechanicsView(
    e:Exercise,
    spec:BiomechanicsSpec,
    progress:Float,
    onScrub:(Float)->Unit,
    onOpenMuscles:()->Unit
) {
    val solved = remember(spec, progress) { BiomechanicsPhysics.solve(spec, progress) }
    val activation = remember(progress, Paper.dark) {
        MuscleActivation.evaluate(progress, floatArrayOf(Paper.prime.red, Paper.prime.green, Paper.prime.blue), Paper.dark)
    }
    var formulaOpen by rememberSaveable(e.fig) { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Interactive 2D Lever & Force Decomposition Plate (synced bidirectionally with 3D timeline)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Paper.canvas)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (activation.phase == MusclePhase.ECCENTRIC) Paper.assist else Paper.prime)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "${spec.muscleLabel} · ${activation.phase.label}",
                    style = Paper.subtitle.copy(fontSize = 14.5.sp),
                    color = Paper.ink,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "拖动联动 3D",
                    style = Paper.micro,
                    color = Paper.tertiary
                )
            }

            // Live physics telemetry chips
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "阻力臂 dR",
                    value = "${(solved.momentArmRatio * 100).roundToInt()}%",
                    accent = if (solved.momentArmRatio >= 0.78f) Paper.prime else Paper.ink,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "旋转分力 Ft",
                    value = "${(solved.tangentialRatio * 100).roundToInt()}%",
                    accent = Paper.positive,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "稳定分力 Fr",
                    value = "${(abs(solved.radialRatio) * 100).roundToInt()}%",
                    accent = Paper.steady,
                    modifier = Modifier.weight(1f)
                )
            }

            // 2D Engineering-Drafting Lever & Force Decomposition Canvas
            val scrubCallback by rememberUpdatedState(onScrub)
            val inkCol = Paper.ink
            val boneCol = Paper.bone
            val primeCol = Color(activation.primeRgb[0], activation.primeRgb[1], activation.primeRgb[2], 1f)
            val loadCol = Paper.warning
            val ftCol = Paper.positive
            val frCol = Paper.steady
            val gridCol = Paper.rule

            Box(
                Modifier.fillMaxWidth()
                    .height(214.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Paper.elevated)
                    .semantics { contentDescription = "运动解剖受力分解图，横向拖动可联动动作角度" }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val calc = { x:Float -> (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) }
                            scrubCallback(calc(down.position.x))
                            drag(down.id) { ch ->
                                ch.consume()
                                scrubCallback(calc(ch.position.x))
                            }
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize().padding(14.dp)) {
                    // Engineering drafting grid
                    val step = 20.dp.toPx()
                    var gx = 0f
                    while (gx <= size.width) {
                        drawLine(gridCol.copy(alpha = 0.55f), Offset(gx, 0f), Offset(gx, size.height), 0.7.dp.toPx())
                        gx += step
                    }
                    var gy = 0f
                    while (gy <= size.height) {
                        drawLine(gridCol.copy(alpha = 0.55f), Offset(0f, gy), Offset(size.width, gy), 0.7.dp.toPx())
                        gy += step
                    }

                    // Coordinate frame: fulcrum near center-left, Y-up math mapped to Canvas Y-down
                    val originScreen = Offset(size.width * 0.44f, size.height * 0.54f)
                    val leverLen = min(size.width * 0.34f, size.height * 0.38f)
                    fun toCanvas(nx:Float, ny:Float) = Offset(
                        originScreen.x + nx * leverLen,
                        originScreen.y - ny * leverLen
                    )

                    fun drawArrow(start:Offset, end:Offset, color:Color, strokeDp:Float, dashed:Boolean = false) {
                        val dx = end.x - start.x
                        val dy = end.y - start.y
                        val l = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (l < 6f) return
                        drawLine(
                            color = color,
                            start = start,
                            end = end,
                            strokeWidth = strokeDp.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
                        )
                        val ang = atan2(dy.toDouble(), dx.toDouble())
                        val head = 7.5.dp.toPx()
                        val p1 = Offset(end.x - head * cos(ang - 0.48).toFloat(), end.y - head * sin(ang - 0.48).toFloat())
                        val p2 = Offset(end.x - head * cos(ang + 0.48).toFloat(), end.y - head * sin(ang + 0.48).toFloat())
                        drawPath(Path().apply { moveTo(end.x, end.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close() }, color)
                    }

                    // 1. ROM arc (startAngleDeg -> peakAngleDeg, inverted Y for canvas sweep)
                    val arcR = leverLen * 0.78f
                    val startCanvasDeg = -spec.startAngleDeg
                    val sweepCanvasDeg = -(spec.peakAngleDeg - spec.startAngleDeg)
                    drawArc(
                        color = gridCol,
                        startAngle = startCanvasDeg,
                        sweepAngle = sweepCanvasDeg,
                        useCenter = false,
                        topLeft = Offset(originScreen.x - arcR, originScreen.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    )

                    val leverEnd = toCanvas(solved.leverEndX, solved.leverEndY)
                    val insPt = toCanvas(solved.insertionX, solved.insertionY)
                    val origPt = toCanvas(spec.originX, spec.originY)

                    // 2. Proximal fixed bone support & muscle origin anchor
                    drawLine(boneCol.copy(alpha = 0.35f), originScreen, origPt, 5.dp.toPx(), StrokeCap.Round)
                    drawCircle(Paper.elevated, 5.5.dp.toPx(), origPt)
                    drawCircle(primeCol, 4.5.dp.toPx(), origPt, style = Stroke(2.dp.toPx()))

                    // 3. Moment arm d_R (perpendicular from fulcrum O to external resistance line through leverEnd)
                    val loadVecCanvas = Offset(solved.loadDirX, -solved.loadDirY)
                    val loadLen = leverLen * 0.62f
                    val loadEnd = Offset(leverEnd.x + loadVecCanvas.x * loadLen, leverEnd.y + loadVecCanvas.y * loadLen)
                    val relX = originScreen.x - leverEnd.x
                    val relY = originScreen.y - leverEnd.y
                    val proj = relX * loadVecCanvas.x + relY * loadVecCanvas.y
                    val foot = Offset(leverEnd.x + loadVecCanvas.x * proj, leverEnd.y + loadVecCanvas.y * proj)
                    // Line of action extension (faint) + moment arm segment
                    drawLine(loadCol.copy(alpha = 0.25f), leverEnd, foot, 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
                    drawLine(loadCol.copy(alpha = 0.72f), originScreen, foot, 1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f)))

                    // 4. Moving lever bone (O -> L)
                    drawLine(inkCol.copy(alpha = 0.14f), originScreen, leverEnd, 11.dp.toPx(), StrokeCap.Round)
                    drawLine(inkCol, originScreen, leverEnd, 4.2.dp.toPx(), StrokeCap.Round)
                    drawCircle(Paper.elevated, 6.5.dp.toPx(), originScreen)
                    drawCircle(inkCol, 5.5.dp.toPx(), originScreen, style = Stroke(2.2.dp.toPx()))
                    drawCircle(inkCol, 2.2.dp.toPx(), originScreen)

                    // 5. External resistance vector F_R at distal end
                    drawArrow(leverEnd, loadEnd, loadCol, 2.6f)
                    drawCircle(loadCol, 4.dp.toPx(), leverEnd)

                    // 6. Muscle fiber line (Origin -> Insertion) thickening with contraction
                    val fiberStroke = 2.4f + 2.4f * activation.contraction
                    drawLine(primeCol.copy(alpha = 0.35f), origPt, insPt, (fiberStroke + 3f).dp.toPx(), StrokeCap.Round)
                    drawLine(
                        primeCol, origPt, insPt, fiberStroke.dp.toPx(), StrokeCap.Round,
                        pathEffect = if (activation.phase == MusclePhase.ECCENTRIC) PathEffect.dashPathEffect(floatArrayOf(9f, 5f)) else null
                    )

                    // 7. Parallelogram Force Decomposition right at Insertion I: Fm = Ft + Fr
                    val vecScale = leverLen * (0.48f + 0.22f * activation.contraction)
                    val fmEnd = Offset(insPt.x + solved.muscleDirX * vecScale, insPt.y - solved.muscleDirY * vecScale)

                    // Unit vector along bone toward fulcrum (-u) in canvas coords
                    val radU = Offset(-solved.leverEndX, solved.leverEndY) // canvas Y inverted
                    val frLen = solved.radialRatio * vecScale
                    val frEnd = Offset(insPt.x + radU.x * frLen, insPt.y + radU.y * frLen)

                    // Tangential component = Fm - Fr (exact orthogonal decomposition!)
                    val ftEnd = Offset(insPt.x + (fmEnd.x - frEnd.x), insPt.y + (fmEnd.y - frEnd.y))

                    // Parallelogram completion dashes
                    drawLine(gridCol, ftEnd, fmEnd, 1.1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
                    drawLine(gridCol, frEnd, fmEnd, 1.1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))

                    // Draw Fr (stabilizing), Ft (rotational), and Fm (resultant muscle pull)
                    drawArrow(insPt, frEnd, frCol, 2.1f, dashed = true)
                    drawArrow(insPt, ftEnd, ftCol, 2.5f)
                    drawArrow(insPt, fmEnd, primeCol, 2.8f)
                    drawCircle(Paper.elevated, 4.5.dp.toPx(), insPt)
                    drawCircle(primeCol, 3.5.dp.toPx(), insPt)
                }

                // Minimal corner annotations on canvas
                Text(
                    "支点：${spec.fulcrumLabel} · 骨杆：${spec.leverBoneLabel}",
                    style = Paper.micro.copy(fontSize = 10.sp),
                    color = Paper.muted,
                    modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 10.dp, vertical = 7.dp)
                )
                Text(
                    spec.loadLabel,
                    style = Paper.micro.copy(fontSize = 10.sp),
                    color = Paper.warning,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            // Crisp legend row
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                VectorKey(Paper.prime, "肌拉力 Fm")
                VectorKey(Paper.positive, "旋转 Ft")
                VectorKey(Paper.steady, "稳定 Fr")
                VectorKey(Paper.warning, "阻力臂 dR")
            }
        }

        // 2. 3-Step Human-Readable Causal Chain ("为什么练到这块肌肉")
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Paper.canvas)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("为什么练到「${spec.muscleLabel}」", style = Paper.subtitle, color = Paper.ink)
            CausalStep("01", "外力方向", spec.resistanceTorqueNote, Paper.warning)
            Rule()
            CausalStep("02", "解剖对抗", spec.muscleActionNote, Paper.prime)
            Rule()
            CausalStep("03", "刺激峰值", spec.peakArmNote, Paper.positive)
            QuietAction("查看起止点与全部参与肌 ›", color = Paper.positive, onClick = onOpenMuscles)
        }

        // 3. Collapsible Deep Formula & Lever Classification Card
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Paper.canvas)
                .padding(horizontal = 14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { formulaOpen = !formulaOpen },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("杠杆分类与力矩公式", style = Paper.subtitle.copy(fontSize = 14.5.sp), modifier = Modifier.weight(1f))
                Text(
                    if (formulaOpen) "收起 ▴" else "展开 ▾",
                    style = Paper.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = Paper.positive
                )
            }
            AnimatedVisibility(
                visible = formulaOpen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.clip(Paper.pill).background(Paper.tint)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(spec.leverClass, style = Paper.caption.copy(fontWeight = FontWeight.SemiBold), color = Paper.positive)
                    }
                    Text(
                        "τ_肌 = F_m · r_m · sinφ   |   F_t = F_m · sinφ（转动）   F_r = F_m · cosφ（稳定）",
                        style = Paper.micro,
                        color = Paper.ink,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Paper.elevated)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                    Text(spec.formulaNote, style = Paper.caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = Paper.muted)
                    BookRows(e)
                }
            }
        }
    }
}

@Composable private fun MetricPill(label:String, value:String, accent:Color, modifier:Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(Paper.elevated)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, style = Paper.micro.copy(fontSize = 10.sp), color = Paper.tertiary, maxLines = 1)
        Text(
            value,
            style = Paper.number.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 1
        )
    }
}

@Composable private fun VectorKey(color:Color, label:String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = Paper.micro.copy(fontSize = 10.5.sp), color = Paper.muted)
    }
}

@Composable private fun CausalStep(num:String, heading:String, body:String, dot:Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            num,
            style = Paper.number.copy(fontWeight = FontWeight.SemiBold),
            color = dot,
            modifier = Modifier.width(26.dp).padding(top = 1.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(heading, style = Paper.caption.copy(fontWeight = FontWeight.SemiBold), color = Paper.ink)
            Text(body, style = Paper.label.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = Paper.muted)
        }
    }
}
