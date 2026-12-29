package com.zane.workout.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zane.workout.coredatabase.*
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

class AtlasTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Test fun jointPlaybackAndReturn(){
        fun waitFor(text:String){
            compose.waitUntil(20000){compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
        }
        waitFor("动作")
        compose.onNodeWithText("动作").performClick()
        waitFor("3D 动画")
        compose.onNodeWithText("3D 动画").performClick()
        compose.onNodeWithText("高位下拉").performClick()
        waitFor("播放动作")
        // Seek to the peak without leaving an infinite frame loop on the test clock.
        compose.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(.5f)}
        waitFor("回解剖")
        compose.waitUntil(20000){compose.onAllNodesWithText("3D 动作示意",substring=true).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("3D 动作示意  ·  顶峰").assertIsDisplayed()
        compose.onNodeWithText("1×").performClick()
        compose.onNodeWithText("2×").assertIsDisplayed()
        compose.onNodeWithText("回解剖").performClick()
        waitFor("播放动作")
        compose.onNodeWithText("回解剖").assertDoesNotExist()
    }

    @Test fun splitSquatScrubbing() {
        fun waitText(value:String) {
            compose.waitUntil(25000){compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()}
        }
        waitText("动作")
        compose.onNodeWithText("动作").performClick()
        compose.waitUntil(10000){compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(hasSetTextAction()).performTextReplacement("Bulgarian")
        waitText("保加利亚分腿蹲")
        compose.onNodeWithText("保加利亚分腿蹲").performClick()
        waitText("播放动作")
        val bar=compose.onNodeWithContentDescription("动作进度")
        for((fraction,label) in listOf(.22f to "向心",.50f to "顶峰",.86f to "离心")){
            bar.performTouchInput { click(percentOffset(fraction,.5f)) }
            waitText("3D 动作示意  ·  "+label)
        }
        compose.onNodeWithText("回解剖").performClick()
        waitText("播放动作")
    }

    @Test fun rankedSearchAndSafety() {
        val index=AtlasIndex(loadCatalog(InstrumentationRegistry.getInstrumentation().targetContext.assets))
        for ((word,expected) in mapOf("二头" to "杠铃弯举","肱二头肌" to "杠铃弯举","腹直肌" to "仰卧卷腹",
            "练背" to "高位下拉","胸肌" to "杠铃卧推","腿后侧" to "罗马尼亚硬拉","平板卧推" to "杠铃卧推",
            "RDL" to "罗马尼亚硬拉","龙门架" to "高位下拉")) {
            assertEquals(word,expected,index.search(word).firstOrNull()?.exercise?.zh)
        }
        assertEquals(listOf(Match.PRIME,Match.PRIME,Match.ASSIST),index.search("肱二头肌").take(3).map {it.kind})
        val risk=index.search("上斜方肌")
        assertEquals(8,risk.size)
        assertTrue(risk.all{it.kind==Match.RISK})
        for(q in listOf("高位下拉 耸肩","高位下拉耸肩","耸肩 高位下拉")){
            val hit=index.search(q).single()
            assertEquals("耸肩",hit.exercise.guides[hit.cue!!].label)
        }
        val a=index.search("上斜方肌 背没感觉")
        assertEquals(a,index.search("背没感觉 上斜方肌"))
        assertEquals(0,a.single().cue)
        for(q in listOf("下背先累","高位下拉手臂先累","卧推胸没感觉")){
            val h=index.search(q).single()
            assertFalse(h.exercise.guides[h.cue!!].compare)
        }
        for(q in listOf("卧推时肩前侧锐痛伴弹响","刺痛","麻木","发麻","放射痛","弹响伴痛","急性拉伤","numbness"))
            assertTrue(q,redFlag(q))
        assertFalse(redFlag("手臂先累"))
    }

    @Test fun searchAndBindings() {
        val catalog=loadCatalog(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertEquals(40,catalog.exercises.size)
        assertEquals(40,catalog.exercises.count{it.motion!=null})
        for(e in catalog.exercises) {
            assertEquals(3,e.verified.distinct().size)
            assertTrue(e.proofs.any{it.key==e.joint && it.excerpt.isNotBlank()})
            assertTrue(e.guides.all{it.change in e.verified && it.check in e.verified})
            for((sex,b) in e.roles) {
                val nodes=catalog.nodes.getValue(sex)
                assertTrue(b.rom.size>=2)
                for(role in listOf(b.prime,b.synergist,b.stabilizer,b.compensation)) {
                    assertTrue(role.isNotEmpty())
                    assertTrue(role.all { nodes.getValue(it).origin.isNotBlank() })
                }
            }
        }
        compose.waitUntil(15000) { compose.onAllNodesWithText("动作").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("动作").performClick()
        val search=hasSetTextAction()
        compose.waitUntil(10000) { compose.onAllNodes(search).fetchSemanticsNodes().isNotEmpty() }
        for((query,target) in listOf("高位下拉" to "高位下拉","杠铃卧推" to "杠铃卧推",
            "罗马尼亚硬拉" to "罗马尼亚硬拉","胸大肌" to "杠铃卧推","肩内收" to "高位下拉",
            "ROMANIAN" to "罗马尼亚硬拉")) {
            compose.onNode(search).performTextReplacement(query)
            compose.onNode(hasText(target) and !search).assertIsDisplayed()
        }
        compose.onNode(search).performTextReplacement("上斜方肌")
        compose.onNodeWithText("高位下拉").assertDoesNotExist()
        compose.onNodeWithText("展开对照").performClick()
        compose.onNodeWithText("高位下拉").assertIsDisplayed()
        compose.onNodeWithText("高位下拉").performClick()
        compose.onNodeWithText("感觉不对？AI 调").performClick()
        // Symptom selection follows the optional 3D marking step.
        compose.onNodeWithText("下一步 · 描述感受 ›").performClick()
        compose.onNodeWithText("目标肌没感觉").performScrollTo().performClick()
        compose.onNodeWithText("仅查本机教材").assertIsDisplayed().performClick()
        compose.onNodeWithText("上臂往身体两侧靠").performScrollTo().assertIsDisplayed()
        val dispatcher=compose.activity.onBackPressedDispatcher
        compose.runOnUiThread{dispatcher.onBackPressed()}
        compose.onNode(search).performScrollTo().performTextReplacement("关节锐痛，弹响伴痛")
        compose.onNodeWithText("检测到急痛",substring=true).assertIsDisplayed()
        compose.onNodeWithText("仅查本机教材").assertIsDisplayed().performClick()
        compose.onNodeWithText(STOP).assertIsDisplayed()
        compose.onNodeWithText("下一组立刻怎么调").assertDoesNotExist()
        compose.onNodeWithText("试了一组 · 有效（存为口令）").assertDoesNotExist()
        compose.onNodeWithText("我知道了 · 返回").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("收起").assertIsDisplayed()
        compose.onNodeWithText("高位下拉").assertIsDisplayed()
        compose.onNode(search).performTextReplacement("卧推时肩前侧锐痛伴弹响")
        compose.onNodeWithText(STOP).assertIsDisplayed()
        compose.onNodeWithText("杠铃卧推").assertDoesNotExist()
    }
}