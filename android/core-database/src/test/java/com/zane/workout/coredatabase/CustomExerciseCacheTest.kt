package com.zane.workout.coredatabase

import org.junit.Assert.*
import org.junit.Test

class CustomExerciseCacheTest {

    @Test fun analyzedExerciseRoundTripsJsonAndConvertsToExercise() {
        val sample = AnalyzedExercise(
            id = "AI.001",
            name = "单臂绳索高位划船",
            en = "Single-Arm High Cable Row",
            region = "背",
            joint = "肩伸",
            direction = "肩关节伸直与肩胛内收",
            refFig = "FIG.012",
            primeZh = listOf("背阔肌", "大圆肌"),
            synergistZh = listOf("菱形肌", "肱二头肌"),
            stabilizerZh = listOf("腹横肌", "腹外斜肌"),
            compensationZh = listOf("上斜方肌"),
            biomechanics = BiomechanicsCatalog.forExercise("FIG.012", "单臂绳索高位划船", "肩伸", "肩关节伸直", "背阔肌"),
            steps = listOf(
                LessonStep("起姿", "高位滑轮单手抓握，核心微收，肩胛先下沉。"),
                LessonStep("拉起", "肘部沿体侧向后下方拉向骨盆，感受背阔肌缩短。"),
                LessonStep("还原", "控制绳索缓慢回放，让背阔肌充分拉长。")
            ),
            cues = listOf("沉肩启动，用肘带向髋部", "躯干保持抗旋转稳定", "离心 2 秒慢放"),
            citations = listOf(Proof("肩伸", "409", "肩关节伸直主要由背阔肌、大圆肌与三角肌后束完成。"))
        )

        val encoded = AnalyzedExerciseCodec.encodeList(listOf(sample))
        val decoded = AnalyzedExerciseCodec.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertEquals(sample.name, decoded[0].name)
        assertEquals(sample.refFig, decoded[0].refFig)
        assertEquals(sample.primeZh, decoded[0].primeZh)
        assertEquals(sample.biomechanics.fulcrumLabel, decoded[0].biomechanics.fulcrumLabel)
        assertEquals(sample.steps.size, decoded[0].steps.size)
        assertEquals(sample.citations.first().excerpt, decoded[0].citations.first().excerpt)
    }
}
