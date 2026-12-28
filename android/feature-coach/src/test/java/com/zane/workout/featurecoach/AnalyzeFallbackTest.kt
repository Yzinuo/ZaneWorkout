package com.zane.workout.featurecoach

import com.zane.workout.coredatabase.*
import org.junit.Assert.*
import org.junit.Test

class AnalyzeFallbackTest {

    private fun miniCatalog():Catalog {
        val dummyNode = Node(1798, "背阔肌", "Latissimus dorsi", 5.0, 4.0, -2.0, "胸腰筋膜", "肱骨小结节嵴", "肩内收、肩伸")
        val pecNode = Node(1939, "胸大肌", "Pectoralis major", 5.0, 5.0, 3.0, "锁骨胸骨", "肱骨大结节嵴", "肩水平内收")
        val quadNode = Node(2077, "股直肌", "Rectus femoris", 5.0, -10.0, 2.0, "髂前下棘", "胫骨粗隆", "伸膝")
        val nodes = mapOf(1798 to dummyNode, 1939 to pecNode, 2077 to quadNode)
        fun mk(fig:String, zh:String, en:String, region:String, joint:String, pid:Int):Exercise {
            val b = Binding(listOf(pid), listOf(pid), listOf(pid), listOf(pid), listOf(0, 90), CameraPreset(0, emptyList()), CameraPreset(0, emptyList()))
            val proof = Proof(joint, "409", "test")
            val reading = Reading("test.pdf", joint, "p.1", "scope", "summary", fig)
            val lesson = Lesson("s", "m", "r", "v", "q？", "c", "st", "w", "cy", "mi", "ch", reading, reading,
                listOf(LessonStep("起姿", "a"), LessonStep("发力", "b"), LessonStep("还原", "c")),
                listOf(Fault("代偿", "why", "cue", "chk", listOf("背阔肌"), proof)))
            return Exercise(fig, zh, en, region, joint, "409", "err", mapOf("Male" to b, "Female" to b), joint,
                listOf("c1", "c2", "c3"), listOf(proof), lesson, null)
        }
        val exs = listOf(
            mk("FIG.001", "高位下拉", "Lat Pulldown", "背", "肩内收", 1798),
            mk("FIG.005", "上斜哑铃卧推", "Incline Press", "胸", "肩屈", 1939),
            mk("FIG.012", "单臂哑铃划船", "One-Arm Row", "背", "肩伸", 1798),
            mk("FIG.020", "杠铃深蹲", "Back Squat", "腿", "膝伸", 2077)
        )
        return Catalog(exs, mapOf("Male" to nodes, "Female" to nodes))
    }

    @Test fun offlineAnalyzerMapsArbitraryOutOfCatalogExercisesToClosestAnatomyAndClip() {
        val cat = miniCatalog()
        val row = inferOfflineAnalysis("单臂绳索高位划船", cat)
        assertEquals("FIG.012", row.refFig)
        assertEquals("背", row.region)
        assertTrue(row.primeZh.contains("背阔肌"))

        val press = inferOfflineAnalysis("史密斯上斜推胸", cat)
        assertEquals("FIG.005", press.refFig)
        assertEquals("胸", press.region)

        val squat = inferOfflineAnalysis("哈克深蹲", cat)
        assertEquals("FIG.020", squat.refFig)
        assertEquals("腿", squat.region)

        // Converts cleanly into an Exercise reusing the matched reference motionFig
        val ex = row.toExercise(cat)
        assertTrue(ex.isCustomAi)
        assertEquals("FIG.012", ex.motionFig)
        assertNotNull(ex.biomechanics)
    }
}
