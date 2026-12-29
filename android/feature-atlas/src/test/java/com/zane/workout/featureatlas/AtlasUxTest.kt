package com.zane.workout.featureatlas

import org.junit.Assert.*
import org.junit.Test

class AtlasUxTest {

    @Test fun lessonStepsRoundTripWithTimelineProgress() {
        for (count in 3..8) {
            var prev = -1f
            for (idx in 0 until count) {
                val p = LessonPhaseSync.progressForStep(idx, count)
                assertTrue("step $idx/$count progress=$p in [0,1]", p in 0f..1f)
                assertTrue("strictly increasing at $idx/$count", p > prev)
                prev = p
                assertEquals(
                    "round-trip failed for step $idx of $count (p=$p)",
                    idx,
                    LessonPhaseSync.stepForProgress(p, count)
                )
            }
            assertEquals(0f, LessonPhaseSync.progressForStep(0, count), 0.001f)
            assertEquals(0, LessonPhaseSync.stepForProgress(-0.2f, count))
            assertEquals(count - 1, LessonPhaseSync.stepForProgress(1.2f, count))
        }
    }

    @Test fun switchingToMusclesTabPreservesPicked3DNode() {
        val keep = resolveTabSwitchSelection(targetTab = 2, currentMarked = 1798)
        assertEquals(1798, keep.marked)
        assertTrue(keep.inspecting)

        val none = resolveTabSwitchSelection(targetTab = 2, currentMarked = null)
        assertNull(none.marked)
        assertFalse(none.inspecting)

        val clearSteps = resolveTabSwitchSelection(targetTab = 0, currentMarked = 1798)
        assertNull(clearSteps.marked)
        assertFalse(clearSteps.inspecting)

        val clearBiomech = resolveTabSwitchSelection(targetTab = 1, currentMarked = 1798)
        assertNull(clearBiomech.marked)
        assertFalse(clearBiomech.inspecting)

        val clearFaults = resolveTabSwitchSelection(targetTab = 3, currentMarked = 1798)
        assertNull(clearFaults.marked)
        assertFalse(clearFaults.inspecting)
    }
}
