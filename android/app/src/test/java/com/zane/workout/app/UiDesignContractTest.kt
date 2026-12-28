package com.zane.workout.app

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class UiDesignContractTest {

    private fun readSource(relPath: String): String {
        val candidates = listOf(
            File(relPath),
            File("..", relPath),
            File("../..", relPath)
        )
        val found = candidates.firstOrNull { it.exists() }
            ?: error("Source file not found from ${File(".").absolutePath}: $relPath")
        return found.readText()
    }

    @Test fun redundantInstructionalCopyIsRemoved() {
        val detail = readSource("feature-atlas/src/main/java/com/zane/workout/featureatlas/Detail.kt")
        assertFalse("Detail top bar should not show internal figure ID", detail.contains("e.fig+\" · \"+e.en"))

        val lessonNotes = readSource("feature-atlas/src/main/java/com/zane/workout/featureatlas/LessonNotes.kt")
        assertFalse("LessonNotes should not pin static red safety disclaimer at top", lessonNotes.contains("立即停练并咨询运动医学医生"))
        assertFalse("LessonNotes should replace 看起点/看发力位 with interactive steps", lessonNotes.contains("\"看发力位\""))

        val coach = readSource("feature-coach/src/main/java/com/zane/workout/featurecoach/Coach.kt")
        assertFalse("Coach should not contain reversed instructional label", coach.contains("轻点下方标签可切换"))
        assertFalse("Coach should not leak DeepSeek/9-books implementation text", coach.contains("DeepSeek 联网检索权威解剖资料"))
        assertFalse("Coach should replace 01 / 02 text with visual step indicator", coach.contains("01 / 02 ·"))

        val planEditor = readSource("feature-workout/src/main/java/com/zane/workout/featureworkout/PlanEditor.kt")
        assertFalse("PlanEditor should not show defensive instructional copy", planEditor.contains("调整顺序不会改变组记录"))
        assertFalse("PlanEditor should not repeat per-card preservation warning", planEditor.contains("已填的组会保留，替换或移除后保存时会再次确认"))

        val stretch = readSource("feature-workout/src/main/java/com/zane/workout/featureworkout/StretchDetail.kt")
        assertFalse("StretchDetail should use icon instead of 点图放大", stretch.contains("\"点图放大\""))
        assertFalse("StretchLightbox should omit gesture tutorial text", stretch.contains("双指缩放 · 双击放大或复原"))

        val today = readSource("feature-workout/src/main/java/com/zane/workout/featureworkout/Today.kt")
        assertFalse("Today AI card should drop verbose marketing blurb", today.contains("结合你的历史成绩与教材，搜索或定制超量恢复与周期突破计划"))
    }

    @Test fun setsQuickActionsAndDesignPrimitivesRespectLayoutRelationships() {
        val sets = readSource("feature-workout/src/main/java/com/zane/workout/featureworkout/Sets.kt")
        assertFalse("Sets quick pills should not host 开始计时 (belongs in top-right timer slot)", sets.contains("Chip(\"开始计时\""))
        assertFalse("Sets quick pills should not host ＋ 热身 (belongs with set card)", sets.contains("Chip(\"＋ 热身\""))

        val paper = readSource("core-designsystem/src/main/java/com/zane/workout/coredesignsystem/Paper.kt")
        assertTrue("Paper should define unified BackButton", paper.contains("fun BackButton("))
        assertTrue("Paper should animate SegmentedPill thumb", paper.contains("animateDpAsState"))
    }
}
