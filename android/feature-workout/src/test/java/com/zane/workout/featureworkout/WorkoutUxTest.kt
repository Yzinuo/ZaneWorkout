package com.zane.workout.featureworkout

import com.zane.workout.coredatabase.Lift
import com.zane.workout.coredatabase.SetLine
import org.junit.Assert.*
import org.junit.Test

class WorkoutUxTest {

    @Test fun firstTapRevealsStepperWithoutForcingKeyboard() {
        val idle = SetEditState()
        val afterFirstTap = idle.onTapSlot(setIndex = 1, field = 0)
        assertEquals(1, afterFirstTap.activeSetIdx)
        assertEquals(-1, afterFirstTap.keyboardField)

        val afterSecondTap = afterFirstTap.onTapSlot(setIndex = 1, field = 0)
        assertEquals(1, afterSecondTap.activeSetIdx)
        assertEquals(0, afterSecondTap.keyboardField)

        val switchToReps = afterSecondTap.onTapSlot(setIndex = 1, field = 1)
        assertEquals(1, switchToReps.activeSetIdx)
        assertEquals(1, switchToReps.keyboardField)

        val tapAnotherRow = switchToReps.onTapSlot(setIndex = 2, field = 0)
        assertEquals(2, tapAnotherRow.activeSetIdx)
        assertEquals(-1, tapAnotherRow.keyboardField)
    }

    @Test fun badgeToggleAndSetCheckClearState() {
        val opened = SetEditState().onTapBadge(0)
        assertEquals(0, opened.activeSetIdx)
        assertEquals(-1, opened.keyboardField)

        val closed = opened.onTapBadge(0)
        assertEquals(-1, closed.activeSetIdx)
        assertEquals(-1, closed.keyboardField)

        val afterCheck = opened.onTapSlot(0, 1).onSetChecked()
        assertEquals(-1, afterCheck.activeSetIdx)
        assertEquals(-1, afterCheck.keyboardField)
    }

    @Test fun reorderLiftsPreservesRecordedSets() {
        val a = Lift("FIG.001", sets = listOf(SetLine("40", "10", done = true)), id = "a")
        val b = Lift("FIG.002", sets = listOf(SetLine("60", "8", done = false)), id = "b")
        val c = Lift("FIG.003", sets = listOf(SetLine("80", "5", done = true)), id = "c")

        val movedDown = reorderLifts(listOf(a, b, c), fromIndex = 0, toIndex = 2)
        assertEquals(listOf("b", "c", "a"), movedDown.map { it.id })
        assertEquals(a.sets, movedDown[2].sets)

        val movedUp = reorderLifts(movedDown, fromIndex = 2, toIndex = 0)
        assertEquals(listOf("a", "b", "c"), movedUp.map { it.id })

        assertEquals(listOf(a, b, c), reorderLifts(listOf(a, b, c), 1, 1))
        assertEquals(listOf(a, b, c), reorderLifts(listOf(a, b, c), -1, 2))
        assertEquals(listOf(a, b, c), reorderLifts(listOf(a, b, c), 0, 99))
    }

    @Test fun stretchCompletionRequiresAllMatchedStretchesDone() {
        assertFalse(allStretchesCompleted(emptyList(), emptySet()))
        assertFalse(allStretchesCompleted(listOf("S01", "S02"), setOf("S01")))
        assertTrue(allStretchesCompleted(listOf("S01", "S02"), setOf("S01", "S02", "S99")))
    }
}
