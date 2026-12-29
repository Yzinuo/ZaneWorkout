package com.zane.workout.featuresettings

import org.junit.Assert.*
import org.junit.Test

class ProfileUxTest {

    @Test fun scrubberMapsFractionsAcrossPoints() {
        assertNull(TrendScrubber.indexForFraction(0.5f, 0))
        assertEquals(0, TrendScrubber.indexForFraction(0.5f, 1))
        assertEquals(0, TrendScrubber.indexForFraction(-0.3f, 5))
        assertEquals(0, TrendScrubber.indexForFraction(0f, 5))
        assertEquals(2, TrendScrubber.indexForFraction(0.5f, 5))
        assertEquals(4, TrendScrubber.indexForFraction(1f, 5))
        assertEquals(4, TrendScrubber.indexForFraction(1.4f, 5))
    }

    @Test fun totalVolumeHeadlineDistinguishesPeriodSumFromScrubbedSession() {
        val pts = listOf("12-20" to 3200f, "12-24" to 4150.5f, "12-28" to 4800f)

        val idle = TrendScrubber.headlineForVolume(
            periodLabel = "近 30 日总容量",
            totalKgText = "12150.5",
            points = pts,
            scrubIndex = null
        )
        assertEquals("近 30 日总容量", idle.caption)
        assertEquals("12150.5", idle.valueText)
        assertTrue(idle.curveHint.contains("单次"))

        val scrubbed = TrendScrubber.headlineForVolume(
            periodLabel = "近 30 日总容量",
            totalKgText = "12150.5",
            points = pts,
            scrubIndex = 1
        )
        assertEquals("12-24 · 单次容量", scrubbed.caption)
        assertEquals("4150.5", scrubbed.valueText)
        assertTrue(scrubbed.isScrubbing)
    }

    @Test fun exerciseHeadlineUpdatesOnScrub() {
        val pts = listOf("12-10" to 82.5f, "12-20" to 85f)
        val idle = TrendScrubber.headlineForExercise(
            exerciseName = "杠铃卧推",
            use1Rm = true,
            defaultValue = "85.0",
            points = pts,
            scrubIndex = null
        )
        assertEquals("杠铃卧推 · 估算 1RM", idle.caption)
        assertEquals("85.0", idle.valueText)
        assertFalse(idle.isScrubbing)

        val scrubbed = TrendScrubber.headlineForExercise(
            exerciseName = "杠铃卧推",
            use1Rm = true,
            defaultValue = "85.0",
            points = pts,
            scrubIndex = 0
        )
        assertEquals("12-10 · 估算 1RM", scrubbed.caption)
        assertEquals("82.5", scrubbed.valueText)
        assertTrue(scrubbed.isScrubbing)
    }
}
