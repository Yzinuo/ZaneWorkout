package com.zane.workout.app

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.zane.workout.coredesignsystem.Paper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val OpalEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val OpalDissolveEase = CubicBezierEasing(0.36f, 0f, 0.2f, 1f)

/**
 * Opal-inspired minimalist cold-launch splash screen for ZaneWorkOut:
 * 1. Dumbbell-Z brand glyph materializes dead-center with subtle coral muscle-slash ignite.
 * 2. Brief poised beat at center.
 * 3. Dumbbell-Z glides smoothly left while "ane" reveals beside it to form the crisp "Zane" lockup.
 * 4. Holds cleanly until app data is ready, then dissolves via Gaussian blur + gentle scale-out.
 */
@Composable
internal fun ZaneSplashOverlay(
    ready: Boolean,
    onFinished: () -> Unit
) {
    val ctx = LocalContext.current
    val readyState by rememberUpdatedState(ready)
    val onFinishedState by rememberUpdatedState(onFinished)

    val reduceMotion = remember(ctx) {
        runCatching {
            Settings.Global.getFloat(
                ctx.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val markEnter = remember { Animatable(0f) }
    val slashIgnite = remember { Animatable(0f) }
    val wordReveal = remember { Animatable(0f) }
    val dissolve = remember { Animatable(0f) }

    var trailingWidthPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            markEnter.snapTo(1f)
            slashIgnite.snapTo(1f)
            wordReveal.snapTo(1f)
            if (!readyState) {
                snapshotFlow { readyState }.filter { it }.first()
            }
            delay(220)
            dissolve.animateTo(1f, tween(240, easing = OpalDissolveEase))
            onFinishedState()
            return@LaunchedEffect
        }

        // Phase 0: clean solid canvas breath matching Opal's opening beat
        delay(90)

        // Phase 1: Dumbbell-Z materializes dead-center + coral diagonal slash ignites
        val igniteJob = launch {
            delay(130)
            slashIgnite.animateTo(1f, tween(260, easing = OpalEaseOut))
        }
        markEnter.animateTo(1f, tween(340, easing = OpalEaseOut))
        igniteJob.join()

        // Phase 2: serene center stillness
        delay(290)

        // Phase 3: Z glides left from exact screen center while "ane" reveals right
        wordReveal.animateTo(1f, tween(450, easing = OpalEaseOut))

        // Phase 4: crisp lockup hold, synchronized with local DB open readiness
        val holdStart = System.nanoTime()
        if (!readyState) {
            snapshotFlow { readyState }.filter { it }.first()
        }
        val elapsedMs = (System.nanoTime() - holdStart) / 1_000_000L
        val remainingHold = (580L - elapsedMs).coerceAtLeast(0L)
        if (remainingHold > 0L) delay(remainingHold)

        // Phase 5: Opal signature Gaussian blur + gentle zoom-out dissolve into Home
        dissolve.animateTo(1f, tween(620, easing = OpalDissolveEase))
        onFinishedState()
    }

    val enterV = markEnter.value
    val slashV = slashIgnite.value
    val revealV = wordReveal.value
    val dissolveV = dissolve.value

    // Backdrop stays opaque during the initial blur bloom, then crossfades cleanly into Home
    val backdropAlpha = (1f - ((dissolveV - 0.28f) / 0.72f).coerceIn(0f, 1f))
    val lockupAlpha = (1f - (dissolveV * 1.15f).coerceIn(0f, 1f))
    val lockupScale = 1f + 0.14f * dissolveV
    val blurRadiusDp = (28f * dissolveV).dp

    val baseDensity = LocalDensity.current
    val aneSlidePx = with(baseDensity) { 12.dp.toPx() }
    val zOffsetX = (trailingWidthPx * 0.5f) * (1f - revealV)
    val aneAlpha = ((revealV - 0.16f) / 0.84f).coerceIn(0f, 1f)
    val aneOffsetX = -aneSlidePx * (1f - revealV)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper.canvas.copy(alpha = backdropAlpha))
            .then(
                if (backdropAlpha > 0.18f) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        // Lock fontScale to 1f inside the brand wordmark so Z glyph & "ane" stay in exact typographic proportion
        CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1f)) {
            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dissolveV > 0.005f) {
                Modifier.blur(blurRadiusDp, BlurredEdgeTreatment.Unbounded)
            } else {
                Modifier
            }

            Box(
                modifier = blurModifier.graphicsLayer {
                    alpha = lockupAlpha
                    scaleX = lockupScale
                    scaleY = lockupScale
                },
                contentAlignment = Alignment.Center
            ) {
                // Soft diffuse bloom fallback for Android 8-11 (API 26-30) where RenderEffect blur is unavailable
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && dissolveV > 0.02f) {
                    ZaneWordmarkRow(
                        zOffsetX = zOffsetX,
                        enterV = enterV,
                        slashV = slashV,
                        aneAlpha = aneAlpha,
                        aneOffsetX = aneOffsetX,
                        onTrailingMeasured = {},
                        modifier = Modifier.graphicsLayer {
                            val haloScale = 1f + 0.07f * dissolveV
                            scaleX = haloScale
                            scaleY = haloScale
                            alpha = (0.32f * (1f - dissolveV)).coerceAtLeast(0f)
                        }
                    )
                }

                ZaneWordmarkRow(
                    zOffsetX = zOffsetX,
                    enterV = enterV,
                    slashV = slashV,
                    aneAlpha = aneAlpha,
                    aneOffsetX = aneOffsetX,
                    onTrailingMeasured = { widthPx ->
                        if (widthPx > 0f && trailingWidthPx == 0f) {
                            trailingWidthPx = widthPx
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ZaneWordmarkRow(
    zOffsetX: Float,
    enterV: Float,
    slashV: Float,
    aneAlpha: Float,
    aneOffsetX: Float,
    onTrailingMeasured: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ZaneDumbbellGlyph(
            modifier = Modifier
                .alignBy { (it.measuredHeight * 0.94f).roundToInt() }
                .size(width = 34.dp, height = 38.dp)
                .graphicsLayer {
                    translationX = zOffsetX
                    alpha = enterV
                    val s = 0.85f + 0.15f * enterV
                    scaleX = s
                    scaleY = s
                },
            slashProgress = slashV
        )

        Text(
            text = "ane",
            modifier = Modifier
                .alignByBaseline()
                .onSizeChanged { onTrailingMeasured(it.width.toFloat()) }
                .padding(start = 3.dp)
                .graphicsLayer {
                    alpha = aneAlpha
                    translationX = aneOffsetX
                },
            style = Paper.display.copy(
                fontSize = 46.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.028).em,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            color = Paper.ink,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Vector Dumbbell-Z monogram mirroring the Nano Banana Concept B app icon
 * (chamfered octagonal weight-plate heads, outer collars, diagonal power bar,
 * and active-muscle coral slash). Adapts cleanly to both Cream Studio & Nocturne.
 */
@Composable
internal fun ZaneDumbbellGlyph(
    modifier: Modifier = Modifier,
    slashProgress: Float = 1f
) {
    val bodyColor = Paper.ink
    val bevelColor = if (Paper.dark) Color(0xFF131312).copy(alpha = 0.12f) else Color(0xFFFFFFFF).copy(alpha = 0.08f)
    val accentColor = Paper.prime

    Canvas(modifier = modifier) {
        // Normalized 100 x 112 coordinate space matching the 444 x 496 master icon bounds
        val sx = size.width / 100f
        val sy = size.height / 112f
        fun x(v: Float) = v * sx
        fun y(v: Float) = v * sy

        val bodyPath = Path().apply {
            // Top-left outer collar -> top-left octagonal weight head -> top shaft -> top-right head -> right collar
            moveTo(x(0f), y(8.5f))
            lineTo(x(5.5f), y(7.5f))
            lineTo(x(5.5f), y(5.0f))
            lineTo(x(10.5f), y(0f))
            lineTo(x(19.5f), y(0f))
            lineTo(x(24.5f), y(6.0f))
            lineTo(x(75.5f), y(6.0f))
            lineTo(x(80.5f), y(0f))
            lineTo(x(89.5f), y(0f))
            lineTo(x(94.5f), y(5.0f))
            lineTo(x(94.5f), y(7.5f))
            lineTo(x(100f), y(8.5f))
            lineTo(x(100f), y(23.5f))
            lineTo(x(94.5f), y(24.5f))
            lineTo(x(94.5f), y(27.0f))
            lineTo(x(89.5f), y(32.0f))
            lineTo(x(87.0f), y(32.0f))

            // Diagonal power bar (bottom-right edge down to bottom shaft)
            lineTo(x(35.5f), y(87.0f))

            // Bottom shaft -> bottom-right octagonal head -> right collar
            lineTo(x(75.5f), y(87.0f))
            lineTo(x(80.5f), y(81.0f))
            lineTo(x(89.5f), y(81.0f))
            lineTo(x(94.5f), y(86.0f))
            lineTo(x(94.5f), y(88.5f))
            lineTo(x(100f), y(89.5f))
            lineTo(x(100f), y(104.5f))
            lineTo(x(94.5f), y(105.5f))
            lineTo(x(94.5f), y(107.0f))
            lineTo(x(89.5f), y(112f))
            lineTo(x(80.5f), y(112f))
            lineTo(x(75.5f), y(106f))
            lineTo(x(24.5f), y(106f))
            lineTo(x(19.5f), y(112f))
            lineTo(x(10.5f), y(112f))
            lineTo(x(5.5f), y(107f))
            lineTo(x(5.5f), y(105.5f))
            lineTo(x(0f), y(104.5f))
            lineTo(x(0f), y(89.5f))
            lineTo(x(5.5f), y(88.5f))
            lineTo(x(5.5f), y(86.0f))
            lineTo(x(10.5f), y(81.0f))
            lineTo(x(13.0f), y(81.0f))

            // Diagonal power bar (top-left edge up to top shaft)
            lineTo(x(64.5f), y(25.0f))

            // Top shaft underside -> top-left weight head -> left collar
            lineTo(x(24.5f), y(25.0f))
            lineTo(x(19.5f), y(32.0f))
            lineTo(x(10.5f), y(32.0f))
            lineTo(x(5.5f), y(27.0f))
            lineTo(x(5.5f), y(24.5f))
            lineTo(x(0f), y(23.5f))
            close()
        }
        drawPath(bodyPath, color = bodyColor)

        // Subtle machined top-facet highlight matching the sculpted icon relief
        val bevelPath = Path().apply {
            moveTo(x(10.5f), y(0f))
            lineTo(x(19.5f), y(0f))
            lineTo(x(24.5f), y(6.0f))
            lineTo(x(75.5f), y(6.0f))
            lineTo(x(80.5f), y(0f))
            lineTo(x(89.5f), y(0f))
            lineTo(x(94.5f), y(5.0f))
            lineTo(x(89.5f), y(8.5f))
            lineTo(x(80.5f), y(8.5f))
            lineTo(x(75.5f), y(12.0f))
            lineTo(x(24.5f), y(12.0f))
            lineTo(x(19.5f), y(8.5f))
            lineTo(x(10.5f), y(8.5f))
            lineTo(x(5.5f), y(5.0f))
            close()
        }
        drawPath(bevelPath, color = bevelColor)

        // Signature coral-vermilion active-muscle slash along the diagonal bar
        val clampedSlash = slashProgress.coerceIn(0f, 1f)
        if (clampedSlash > 0.005f) {
            val slashPath = Path().apply {
                moveTo(x(64.5f), y(39.0f))
                lineTo(x(63.0f), y(47.2f))
                lineTo(x(35.5f), y(75.0f))
                lineTo(x(37.0f), y(66.8f))
                close()
            }
            // Diagonal ignite sweep from bottom-left to top-right
            val revealRight = x(34f + (67f - 34f) * clampedSlash)
            clipRect(left = 0f, top = 0f, right = revealRight, bottom = size.height) {
                drawPath(slashPath, color = accentColor.copy(alpha = clampedSlash))
            }
        }
    }
}
