package com.zane.workout.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zane.workout.featurecoach.Config
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LessonFlowTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Test fun temporaryKeyRequiresSecureTransport(){
        val unsafe=Config("http://192.168.1.10:8765","","","dummy")
        assertTrue(runCatching{unsafe.validate()}.isFailure)
        unsafe.copy(base="http://127.0.0.1:8765").validate()
    }

    @Test fun benchWalkthroughAndWristCorrection(){
        fun click(label:String){
            compose.waitUntil(20000){compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText(label).performScrollTo().performClick()
        }
        compose.waitUntil(20000){compose.onAllNodesWithText("动作解剖库").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("动作解剖库").performClick()
        compose.waitUntil(10000){compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(hasSetTextAction()).performTextReplacement("杠铃卧推")
        compose.onNode(hasText("杠铃卧推") and !hasSetTextAction()).performClick()
        compose.waitUntil(15000){compose.onAllNodesWithText("动作要点").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("双眼在架上",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("小鱼际贴杆",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("回架").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("手腕后折").assertDoesNotExist()
        click("易错点")
        click("手腕后折")
        compose.onNodeWithText("重力线离腕关节更远",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("侧看杠心在前臂延长线上").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("桡侧腕屈肌",substring=true).performScrollTo().assertIsDisplayed()
        click("腕屈 · 附录 p.410")
        compose.onNodeWithText("腕 屈 桡侧腕屈肌",substring=true).performScrollTo().assertIsDisplayed()
        click("推不稳")
        compose.onNodeWithText("参与对照 ›").assertDoesNotExist()
        click("手腕后折")
        click("带入纠偏 ›")
        compose.waitUntil(15000){compose.onAllNodesWithText("02 / 02 · 补充感受").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("仅查本机教材").performClick()
        compose.waitUntil(15000){compose.onAllNodesWithText("先回架，杠放回掌根，拇指绕杆握紧").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("先回架，杠放回掌根，拇指绕杆握紧").assertIsDisplayed()
    }

    @Test fun selfCheckTravelsFromAtlasToCoach(){
        fun waitText(label:String){
            compose.waitUntil(25000){compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
        }
        waitText("动作解剖库")
        compose.onNodeWithText("动作解剖库").performClick()
        compose.waitUntil(10000){compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(hasSetTextAction()).performTextReplacement("Pec Deck")
        waitText("蝴蝶机夹胸")
        compose.onNodeWithText("蝴蝶机夹胸").performClick()
        waitText("动作要点")
        compose.onNodeWithText("把两侧大臂向胸前合拢",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("PDF 页 75",substring=true).assertDoesNotExist()
        compose.onNodeWithText("教材依据").performScrollTo().performClick()
        compose.onNodeWithText("PDF 页 75",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("什么时候增加难度？").performScrollTo().performClick()
        compose.onNodeWithText("PDF 页 516",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("什么时候增加难度？").performScrollTo().performClick()
        compose.onNodeWithText("看发力位").performScrollTo().performClick()
        waitText("回解剖")
        compose.onNodeWithText("有").performScrollTo().performClick()
        compose.onNodeWithText("带着这次观察去纠偏 ›").performScrollTo().performClick()
        waitText("02 / 02 · 补充感受")
        compose.onNodeWithText("DeepSeek 联网检索权威解剖资料").performScrollTo().assertIsDisplayed()
        // Opt in only on an isolated emulator with adb reverse and a server-side model key.
        if(InstrumentationRegistry.getArguments().getString("liveCoach")=="yes"){
            val ctx=compose.activity
            val prior=Config.read(ctx)
            try {
                Config("http://127.0.0.1:18765","","","").save(ctx)
                compose.onNodeWithText("AI 解剖分析与改法").performClick()
                waitText("为什么会这样 · 解剖力学原因")
                compose.onNodeWithText("参考出处",substring=true).performScrollTo().performClick()
                compose.onNodeWithText("PDF 页 75",substring=true).assertIsDisplayed()
                return
            } finally {prior.save(ctx)}
        }
        compose.onNodeWithText("仅查本机教材").performClick()
        waitText("为什么会这样 · 解剖力学原因")
        compose.onNodeWithText("降低一档配重，保持肘角，让上臂合拢").assertIsDisplayed()
    }
}
