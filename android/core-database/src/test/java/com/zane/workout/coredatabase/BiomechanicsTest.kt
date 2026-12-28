package com.zane.workout.coredatabase

import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class BiomechanicsTest {

    @Test fun forceDecompositionSatisfiesPythagoreanAndMomentArmPhysics() {
        val curl = BiomechanicsCatalog.forExercise("FIG.033", "杠铃弯举", "肘屈", "肘关节屈曲", "肱二头肌")
        // Horizontal forearm (0 deg) under vertical gravity (-90 deg) => moment arm = 1.0
        val horizSpec = curl.copy(startAngleDeg = -90f, peakAngleDeg = 0f, loadDirDeg = -90f)
        val atStart = BiomechanicsPhysics.solve(horizSpec, 0.0f)
        val atPeak = BiomechanicsPhysics.solve(horizSpec, 0.5f)

        assertEquals(0f, atStart.momentArmRatio, 0.02f)
        assertEquals(1f, atPeak.momentArmRatio, 0.02f)

        for (p in listOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 0.95f)) {
            val s = BiomechanicsPhysics.solve(curl, p)
            val norm = hypot(s.tangentialRatio.toDouble(), s.radialRatio.toDouble()).toFloat()
            assertEquals("Ft^2 + Fr^2 == 1 at p=$p", 1f, norm, 0.01f)
            assertTrue("momentArm in [0,1] at p=$p", s.momentArmRatio in 0f..1f)
        }
    }

    @Test fun all40CatalogExercisesHaveCompleteBiomechanicsSpecs() {
        for (i in 1..40) {
            val fig = "FIG." + i.toString().padStart(3, '0')
            val spec = BiomechanicsCatalog.forExercise(fig, "动作$i", "关节$i", "方向$i", "主练肌$i")
            assertTrue("$fig fulcrum blank", spec.fulcrumLabel.isNotBlank())
            assertTrue("$fig lever blank", spec.leverBoneLabel.isNotBlank())
            assertTrue("$fig load blank", spec.loadLabel.isNotBlank())
            assertTrue("$fig resistance note blank", spec.resistanceTorqueNote.isNotBlank())
            assertTrue("$fig muscle note blank", spec.muscleActionNote.isNotBlank())
            assertTrue("$fig peak arm note blank", spec.peakArmNote.isNotBlank())
            assertTrue("$fig formula note blank", spec.formulaNote.isNotBlank())
            assertTrue("$fig insertionFraction out of range", spec.insertionFraction in 0.12f..0.65f)
            val solved = BiomechanicsPhysics.solve(spec, 0.35f)
            assertTrue("$fig tangential finite", solved.tangentialRatio.isFinite())
        }
    }
}
