package com.zane.workout.coredesignsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

private data class RegionMasks(val region: String, val front: Int, val back: Int)

private val bodyRegionMasks = listOf(
    RegionMasks("胸", R.drawable.body_mask_chest_front, R.drawable.body_mask_chest_back),
    RegionMasks("背", R.drawable.body_mask_back_front, R.drawable.body_mask_back_back),
    RegionMasks("肩", R.drawable.body_mask_shoulder_front, R.drawable.body_mask_shoulder_back),
    RegionMasks("腿", R.drawable.body_mask_leg_front, R.drawable.body_mask_leg_back),
    RegionMasks("臀", R.drawable.body_mask_glute_front, R.drawable.body_mask_glute_back),
    RegionMasks("手臂", R.drawable.body_mask_arm_front, R.drawable.body_mask_arm_back),
    RegionMasks("核心", R.drawable.body_mask_core_front, R.drawable.body_mask_core_back)
)

@Composable
fun VesaliusBodyMap(
    planned: Set<String>,
    active: Set<String>,
    done: Set<String>,
    modifier: Modifier = Modifier
) {
    val baseColor = if (Paper.dark) Paper.muted.copy(alpha = 0.62f) else Paper.strong.copy(alpha = 0.56f)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(false to R.drawable.body_front, true to R.drawable.body_back).forEach { (isBack, baseRes) ->
            Box(Modifier.fillMaxHeight().aspectRatio(160f / 346f)) {
                Image(
                    painter = painterResource(baseRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(baseColor),
                    modifier = Modifier.fillMaxSize()
                )
                bodyRegionMasks.forEach { mask ->
                    val targetColor = when {
                        mask.region in done -> Paper.positive
                        mask.region in active -> Paper.prime
                        mask.region in planned -> Paper.prime.copy(alpha = 0.30f)
                        else -> Color.Transparent
                    }
                    val animatedColor by animateColorAsState(
                        targetValue = targetColor,
                        animationSpec = tween(260),
                        label = "body_${mask.region}_$isBack"
                    )
                    if (animatedColor.alpha > 0.01f) {
                        Image(
                            painter = painterResource(if (isBack) mask.back else mask.front),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(animatedColor),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}
