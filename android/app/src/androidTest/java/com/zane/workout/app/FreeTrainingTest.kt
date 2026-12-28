package com.zane.workout.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.zane.workout.coredatabase.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FreeTrainingTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Test fun selectExerciseThenFinishExplicitly(){
        compose.waitUntil(20000){compose.onAllNodesWithText("训练").fetchSemanticsNodes().isNotEmpty()}
        val t=Training.open(compose.activity)
        val before=t.diary.value.today
        org.junit.Assume.assumeTrue(before.lifts.isEmpty())
        try {
            compose.onNodeWithText("立即开始锻炼").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("搜索训练动作").performTextInput("杠铃卧推")
            compose.onNode(hasText("杠铃卧推") and !hasSetTextAction()).performClick()
            compose.onNodeWithText("完成第 1 组").assertIsDisplayed()
            val day=t.diary.value.today
            val lift=day.lifts.single()
            assertEquals(3,lift.workingTotal)
            val done=SetLine("60","8",true)
            t.edit(day.change(lift.copy(sets=listOf(done,done,SetLine()))))
            compose.onNodeWithText("完成第 3 组").performClick()
            compose.onNodeWithText("添加下个动作").assertIsDisplayed()
            compose.onNodeWithText("结束休息").assertExists()
            assertNotNull(RestAlerts.restore(compose.activity))
            compose.onNodeWithText("今日完训").assertDoesNotExist()
            compose.onNodeWithText("结束训练").performClick()
            compose.onNodeWithText("今日完训").assertIsDisplayed()
            assertNull(RestAlerts.restore(compose.activity))
            compose.onNodeWithText("本次第 3 组  60 kg × 8").assertIsDisplayed()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("今日拉伸"))
            compose.onNodeWithText("1440",substring=true).assertDoesNotExist()
            compose.onNodeWithText("我的").performClick()
            compose.onNodeWithText("总容量",substring=true).assertDoesNotExist()
            compose.onNodeWithText("正式组数").assertIsDisplayed()
        } finally {
            RestAlerts.cancel(compose.activity)
            t.edit(before)
            t.awaitWrites()
        }
    }

    @Test fun previousSetRetainsWorkingOrdinal(){
        val work=SetLine("60","9",true)
        val lift=Lift("bench",sets=listOf(work.copy(warmup=true),SetLine(),work))
        val previous=Session("2026-12-01",lifts=listOf(lift))
        val diary=Diary("2026-12-02",mapOf(previous.date to previous),emptyMap())
        assertEquals(work,diary.last("bench").getOrNull(1))
        assertFalse(diary.last("bench").first().done)
    }
}
