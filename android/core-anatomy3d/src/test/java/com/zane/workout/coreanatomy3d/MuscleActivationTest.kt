package com.zane.workout.coreanatomy3d

import org.junit.Assert.*
import org.junit.Test

class MuscleActivationTest {

    @Test fun phasesAndContractionFollowConcentricPeakEccentricCurve() {
        val base = floatArrayOf(0.82f, 0.26f, 0.23f)
        val start = MuscleActivation.evaluate(0.0f, base, dark = false)
        val midConc = MuscleActivation.evaluate(0.25f, base, dark = false)
        val peak = MuscleActivation.evaluate(0.50f, base, dark = false)
        val midEcc = MuscleActivation.evaluate(0.75f, base, dark = false)
        val end = MuscleActivation.evaluate(1.0f, base, dark = false)

        assertEquals(MusclePhase.CONCENTRIC, midConc.phase)
        assertEquals(MusclePhase.PEAK, peak.phase)
        assertEquals(MusclePhase.ECCENTRIC, midEcc.phase)

        assertTrue("start < midConc", start.contraction < midConc.contraction)
        assertTrue("midConc < peak", midConc.contraction < peak.contraction)
        assertEquals(1.0f, peak.contraction, 0.01f)
        assertTrue("peak emissive highlight", peak.emissive > start.emissive)
        assertTrue("midEcc < peak", midEcc.contraction < peak.contraction)
        assertTrue("end near start", end.contraction < 0.1f)
        assertTrue("eccentric keeps visible tension", midEcc.tension >= 0.45f)

        // Concentric vs Eccentric at similar contraction produce distinguishable color cues
        val colorDiff = kotlin.math.abs(midConc.primeRgb[0] - midEcc.primeRgb[0]) +
            kotlin.math.abs(midConc.primeRgb[1] - midEcc.primeRgb[1]) +
            kotlin.math.abs(midConc.primeRgb[2] - midEcc.primeRgb[2])
        assertTrue("concentric and eccentric tones should differ ($colorDiff)", colorDiff > 0.03f)

        for (r in listOf(start, midConc, peak, midEcc, end)) {
            assertEquals(3, r.primeRgb.size)
            assertTrue(r.primeRgb.all { it in 0f..1f })
        }
    }
}
