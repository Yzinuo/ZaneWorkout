package com.zane.workout.coreanatomy3d

import androidx.compose.ui.geometry.Offset

enum class MusclePhase(val label:String, val shortLabel:String, val cue:String) {
    CONCENTRIC("向心缩短", "向心", "肌纤维缩短发力"),
    PEAK("顶峰收缩", "顶峰", "最大收缩张力"),
    ECCENTRIC("离心拉长", "离心", "受力控制拉长")
}

data class ActivationReadout(
    val phase:MusclePhase,
    val contraction:Float,
    val tension:Float,
    val primeRgb:FloatArray,
    val emissive:Float
)

data class PullLine(
    val origin:Offset,
    val insertion:Offset,
    val phase:MusclePhase,
    val label:String
)

object MuscleActivation {
    private fun smooth(t:Float):Float {
        val u = t.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    private fun clamp01(v:Float) = v.coerceIn(0f, 1f)

    fun evaluate(progress:Float, baseRgb:FloatArray, dark:Boolean):ActivationReadout {
        val p = progress.coerceIn(0f, 1f)
        val phase = when {
            p < 0.46f -> MusclePhase.CONCENTRIC
            p <= 0.54f -> MusclePhase.PEAK
            else -> MusclePhase.ECCENTRIC
        }
        val contraction = when (phase) {
            MusclePhase.CONCENTRIC -> smooth(p / 0.46f)
            MusclePhase.PEAK -> 1f
            MusclePhase.ECCENTRIC -> smooth((1f - p) / 0.46f)
        }
        val tension = when (phase) {
            MusclePhase.CONCENTRIC -> 0.35f + 0.65f * contraction
            MusclePhase.PEAK -> 1f
            MusclePhase.ECCENTRIC -> 0.48f + 0.52f * contraction
        }

        val r0 = baseRgb.getOrElse(0) { 0.82f }
        val g0 = baseRgb.getOrElse(1) { 0.26f }
        val b0 = baseRgb.getOrElse(2) { 0.23f }

        // Concentric: deeper stretched crimson -> bright saturated vermilion flush at peak.
        // Eccentric: warm terracotta/amber-red shift to visually distinguish lengthening under load.
        val (r, g, b, emissive) = when (phase) {
            MusclePhase.CONCENTRIC -> {
                val lift = contraction
                val rr = clamp01(r0 * (0.82f + 0.26f * lift))
                val gg = clamp01(g0 * (0.98f - 0.32f * lift))
                val bb = clamp01(b0 * (1.02f - 0.36f * lift))
                val em = (if (dark) 0.04f else 0.02f) + 0.14f * lift
                Quad(rr, gg, bb, em)
            }
            MusclePhase.PEAK -> {
                val rr = clamp01(r0 * 1.08f)
                val gg = clamp01(g0 * 0.66f)
                val bb = clamp01(b0 * 0.62f)
                val em = if (dark) 0.22f else 0.18f
                Quad(rr, gg, bb, em)
            }
            MusclePhase.ECCENTRIC -> {
                val stretch = 1f - contraction
                val rr = clamp01(r0 * (0.92f + 0.08f * contraction))
                val gg = clamp01(g0 * (0.82f + 0.56f * stretch))
                val bb = clamp01(b0 * (0.64f + 0.14f * stretch))
                val em = (if (dark) 0.05f else 0.03f) + 0.09f * contraction
                Quad(rr, gg, bb, em)
            }
        }
        return ActivationReadout(
            phase = phase,
            contraction = contraction,
            tension = tension,
            primeRgb = floatArrayOf(r, g, b),
            emissive = emissive
        )
    }

    private data class Quad(val r:Float, val g:Float, val b:Float, val em:Float)
}
