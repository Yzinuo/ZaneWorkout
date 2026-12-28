package com.zane.workout.coredatabase

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

data class BiomechanicsSpec(
    val fulcrumLabel:String,
    val leverBoneLabel:String,
    val loadLabel:String,
    val muscleLabel:String,
    val leverClass:String,
    val startAngleDeg:Float,
    val peakAngleDeg:Float,
    val loadDirDeg:Float,
    val originX:Float,
    val originY:Float,
    val insertionFraction:Float,
    val resistanceTorqueNote:String,
    val muscleActionNote:String,
    val peakArmNote:String,
    val formulaNote:String
)

data class SolvedMechanics(
    val progress:Float,
    val leverAngleDeg:Float,
    val leverEndX:Float,
    val leverEndY:Float,
    val insertionX:Float,
    val insertionY:Float,
    val muscleDirX:Float,
    val muscleDirY:Float,
    val loadDirX:Float,
    val loadDirY:Float,
    val tangentialRatio:Float,
    val radialRatio:Float,
    val momentArmRatio:Float,
    val shorteningRatio:Float,
    val pullAngleDeg:Float
)

object BiomechanicsPhysics {
    private fun smooth(t:Float):Float {
        val u = t.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    fun contractionProgress(progress:Float):Float {
        val p = progress.coerceIn(0f, 1f)
        return when {
            p < 0.46f -> smooth(p / 0.46f)
            p <= 0.54f -> 1f
            else -> smooth((1f - p) / 0.46f)
        }
    }

    fun solve(spec:BiomechanicsSpec, progress:Float):SolvedMechanics {
        val u = contractionProgress(progress)
        val angleDeg = spec.startAngleDeg + (spec.peakAngleDeg - spec.startAngleDeg) * u
        val rad = Math.toRadians(angleDeg.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()

        val ix = ux * spec.insertionFraction
        val iy = uy * spec.insertionFraction

        val startRad = Math.toRadians(spec.startAngleDeg.toDouble())
        val startIx = cos(startRad).toFloat() * spec.insertionFraction
        val startIy = sin(startRad).toFloat() * spec.insertionFraction
        val startLen = hypot((spec.originX - startIx).toDouble(), (spec.originY - startIy).toDouble()).toFloat().coerceAtLeast(0.05f)

        val peakRad = Math.toRadians(spec.peakAngleDeg.toDouble())
        val peakIx = cos(peakRad).toFloat() * spec.insertionFraction
        val peakIy = sin(peakRad).toFloat() * spec.insertionFraction
        val peakLen = hypot((spec.originX - peakIx).toDouble(), (spec.originY - peakIy).toDouble()).toFloat().coerceAtLeast(0.05f)

        val mxRaw = spec.originX - ix
        val myRaw = spec.originY - iy
        val curLen = hypot(mxRaw.toDouble(), myRaw.toDouble()).toFloat().coerceAtLeast(0.001f)
        val mx = mxRaw / curLen
        val my = myRaw / curLen

        // Decompose muscle pull vector along (-u) [radial joint stabilization] and perpendicular to u [tangential torque]
        val radial = (mx * (-ux) + my * (-uy)).coerceIn(-1f, 1f)
        val cross = (ux * my - uy * mx)
        val tangential = abs(cross).coerceIn(0f, 1f)
        val pullAngleDeg = Math.toDegrees(acos(radial.toDouble().coerceIn(-1.0, 1.0))).toFloat()

        val loadRad = Math.toRadians(spec.loadDirDeg.toDouble())
        val lx = cos(loadRad).toFloat()
        val ly = sin(loadRad).toFloat()
        val momentArm = abs(ux * ly - uy * lx).coerceIn(0f, 1f)

        val span = (startLen - peakLen)
        val shortening = if (abs(span) > 0.01f) ((startLen - curLen) / span).coerceIn(0f, 1f) else u

        return SolvedMechanics(
            progress = progress.coerceIn(0f, 1f),
            leverAngleDeg = angleDeg,
            leverEndX = ux,
            leverEndY = uy,
            insertionX = ix,
            insertionY = iy,
            muscleDirX = mx,
            muscleDirY = my,
            loadDirX = lx,
            loadDirY = ly,
            tangentialRatio = tangential,
            radialRatio = radial,
            momentArmRatio = momentArm,
            shorteningRatio = shortening,
            pullAngleDeg = pullAngleDeg
        )
    }
}

object BiomechanicsCatalog {
    fun forExercise(fig:String, zh:String, joint:String, direction:String, primeName:String):BiomechanicsSpec {
        val m = primeName.ifBlank { "目标主练肌" }
        return when (fig) {
            "FIG.001", "FIG.009" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = "肱骨（上臂）",
                loadLabel = if (fig == "FIG.001") "上方绳索拉力" else "悬垂体重拉力",
                muscleLabel = "背阔肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = 72f,
                peakAngleDeg = -58f,
                loadDirDeg = 90f,
                originX = -0.18f,
                originY = -0.78f,
                insertionFraction = 0.30f,
                resistanceTorqueNote = "上方绳索/体重将上臂向上拉起，对肩关节产生「外展」外力矩。",
                muscleActionNote = "背阔肌起于胸腰筋膜与下胸椎、止于肱骨小结节嵴，肌纤维斜向内下，收缩时拉近肱骨与躯干直接产生肩内收力矩。",
                peakArmNote = "当上臂下拉至接近水平（约 90° 外展）时，绳索/重力相对肩关节的阻力臂最大，背阔肌需输出的旋转分力 Ft 达到峰值。",
                formulaNote = "肩关节内收三类杠杆：τ_肌 = F_m · r_m · sinφ 必须克服 τ_阻 = F_R · L · sinθ；接近 90° 外展时 sinθ → 1，阻力臂最长。"
            )
            "FIG.002", "FIG.004", "FIG.006" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = "肱骨（上臂）",
                loadLabel = if (fig == "FIG.006") "地面反作用力" else "竖直重力负荷",
                muscleLabel = "胸大肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -18f,
                peakAngleDeg = 76f,
                loadDirDeg = -90f,
                originX = -0.68f,
                originY = 0.08f,
                insertionFraction = 0.32f,
                resistanceTorqueNote = "底端重力向下压迫杠铃/哑铃，试图把上臂拉向身体后侧，产生「肩水平外展」外力矩。",
                muscleActionNote = "胸大肌起于胸骨与锁骨内侧、横向止于肱骨大结节嵴，收缩时将肱骨沿水平面向胸前拉拢，精确对抗水平外展力矩。",
                peakArmNote = "上臂处于水平位置（底端刚推起阶段）时，负荷相对肩关节的水平阻力臂最大，胸大肌在拉长位承受最高机械张力。",
                formulaNote = "肩水平内收三类杠杆：τ_阻 = F_g · d_R，上臂水平时 d_R 最大；推至顶端肘接近锁定时 d_R 缩小，张力转由骨骼承重。"
            )
            "FIG.005" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = "肱骨（上臂）",
                loadLabel = "竖直重力负荷",
                muscleLabel = "胸大肌锁骨部 · 三角肌前束",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -25f,
                peakAngleDeg = 68f,
                loadDirDeg = -90f,
                originX = -0.56f,
                originY = 0.32f,
                insertionFraction = 0.32f,
                resistanceTorqueNote = "上斜仰卧时重力仍竖直向下，相对躯干纵轴产生「肩伸 + 水平外展」复合外力矩。",
                muscleActionNote = "胸大肌锁骨部（上胸）与三角肌前束肌纤维呈斜向上内走行，收缩拉力线与斜向推举轨迹高度重合，成为主导发力肌。",
                peakArmNote = "哑铃下放至上臂与地面平行附近时阻力臂达到最大，上胸纤维在充分拉长状态下爆发最大切向分力 Ft。",
                formulaNote = "靠背上斜 30°–45° 改变了重力相对胸骨的角度，使胸大肌锁骨部肌纤维与力矩平面夹角趋近最优，提高上胸力矩占比。"
            )
            "FIG.007", "FIG.008" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = "上臂 + 前臂",
                loadLabel = if (fig == "FIG.007") "侧后方绳索拉力" else "器械凸轮横向阻力",
                muscleLabel = "胸大肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -15f,
                peakAngleDeg = 78f,
                loadDirDeg = -135f,
                originX = -0.72f,
                originY = 0.14f,
                insertionFraction = 0.30f,
                resistanceTorqueNote = "绳索/器械从侧后方向外拉开双臂，持续施加「肩水平外展」力矩，且锁住微屈肘以消除三头肌分流。",
                muscleActionNote = "胸大肌扇形纤维跨过肩关节前方，沿水平面拉动肱骨向胸骨中线合拢，是纯单关节水平内收的主动肌。",
                peakArmNote = "由于阻力线来自侧后方，中段至合拢前阻力臂保持饱满，胸大肌在缩短位依然能获得持续张力。",
                formulaNote = "单关节隔离力学：保持肘角恒定后，外力矩全部集中于肩关节水平内收轴（τ = F_cable · L_arm · sinθ）。"
            )
            "FIG.003", "FIG.028", "FIG.029", "FIG.031" -> BiomechanicsSpec(
                fulcrumLabel = "髋关节",
                leverBoneLabel = if (fig == "FIG.003") "躯干 + 骨盆" else "股骨 / 骨盆杠杆",
                loadLabel = if (fig == "FIG.031") "前方绳索阻力" else "竖直重力负荷",
                muscleLabel = if (fig == "FIG.003") "腘绳肌 · 臀大肌" else "臀大肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = if (fig == "FIG.003") 18f else -42f,
                peakAngleDeg = if (fig == "FIG.003") 86f else 12f,
                loadDirDeg = if (fig == "FIG.031") 180f else -90f,
                originX = -0.58f,
                originY = -0.22f,
                insertionFraction = 0.34f,
                resistanceTorqueNote = if (fig == "FIG.003") "杠铃贴腿下放时，重力试图把躯干向下折叠，对髋关节产生巨大「屈髋」外力矩。" else "杠铃/绳索阻力压在髋部或脚踝，试图让髋关节发生「屈曲」。",
                muscleActionNote = "臀大肌与腘绳肌起于骨盆后侧/坐骨结节、止于股骨后方与胫骨，收缩时把股骨向后拉或把骨盆向前顶起，精准产生伸髋力矩。",
                peakArmNote = if (fig == "FIG.003") "躯干俯身接近水平（底端）时髋部水平阻力臂最大，腘绳肌在长肌节拉长位张力峰值最高。" else "臀部推至顶峰接近水平（臀推）或大腿后伸接近垂直绳索时，阻力臂最大，臀大肌在缩短位充分吃力。",
                formulaNote = "髋伸力学：τ_髋 = F_R · d_髋；保持杠铃紧贴大腿可缩短对腰椎的多余阻力臂，将力矩集中于髋伸肌群。"
            )
            "FIG.010", "FIG.011", "FIG.012", "FIG.013" -> BiomechanicsSpec(
                fulcrumLabel = if (fig == "FIG.010") "肩胛胸壁 + 肩关节" else "肩关节",
                leverBoneLabel = "肱骨（上臂）",
                loadLabel = if (fig in listOf("FIG.011", "FIG.012")) "竖直重力负荷" else "前方绳索拉力",
                muscleLabel = if (fig == "FIG.010") "中斜方肌 · 菱形肌 · 背阔肌" else "背阔肌 · 大圆肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = if (fig in listOf("FIG.011", "FIG.012")) -82f else 22f,
                peakAngleDeg = if (fig in listOf("FIG.011", "FIG.012")) -18f else -62f,
                loadDirDeg = if (fig in listOf("FIG.011", "FIG.012")) -90f else 155f,
                originX = -0.55f,
                originY = -0.45f,
                insertionFraction = 0.30f,
                resistanceTorqueNote = "绳索/重力把上臂向前拉直或向下拉离躯干，对肩关节产生「肩屈」与「肩胛前伸」外力矩。",
                muscleActionNote = "背阔肌、大圆肌与中背菱形肌/中斜方肌从脊柱连接至肱骨与肩胛内缘，收缩时将上臂向后拉并夹紧肩胛骨，直接对抗外力矩。",
                peakArmNote = "当上臂与阻力线接近 90° 夹角（拉起中后段）时阻力臂最长，背阔肌与中背产生最高切向旋转分力 Ft。",
                formulaNote = "肩伸三类杠杆：保持肘微屈且沿体侧后拉，使力臂落在肩关节矢状面内，减少二头肌屈肘分担。"
            )
            "FIG.014", "FIG.015", "FIG.016" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = "肱骨 + 前臂",
                loadLabel = "竖直重力（哑铃）",
                muscleLabel = when (fig) {
                    "FIG.014" -> "三角肌前束 · 中束"
                    "FIG.015" -> "三角肌中束"
                    else -> "三角肌前束"
                },
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = if (fig == "FIG.014") 10f else -78f,
                peakAngleDeg = if (fig == "FIG.014") 82f else 4f,
                loadDirDeg = -90f,
                originX = -0.22f,
                originY = 0.56f,
                insertionFraction = 0.28f,
                resistanceTorqueNote = "哑铃重力竖直向下，试图让上臂自然下垂回落，对肩关节产生「肩内收 / 肩伸」外力矩。",
                muscleActionNote = "三角肌起于锁骨外侧/肩峰、止于肱骨三角肌粗隆，跨过肩关节上方与外侧，收缩时拉起肱骨产生肩外展/肩屈力矩。",
                peakArmNote = if (fig == "FIG.014") "哑铃推举底端上臂接近水平时肩关节阻力臂最大，推至头顶上方时阻力臂逐渐减小。" else "当手臂平举至与地面平行（90°）时，重力臂 d_R 达到 100% 最大值，三角肌承受最高张力。",
                formulaNote = "肩外展典型三类杠杆：三角肌附着点距支点很近（动力臂短），平举时阻力臂最长，因此需要很大肌力 F_m（且轴向分力 F_r 帮助稳定肱骨头）。"
            )
            "FIG.017", "FIG.018", "FIG.019" -> BiomechanicsSpec(
                fulcrumLabel = "肩关节",
                leverBoneLabel = if (fig == "FIG.019") "肱骨长轴 + 前臂" else "肱骨（上臂）",
                loadLabel = if (fig == "FIG.017") "竖直重力（哑铃）" else "前方绳索拉力",
                muscleLabel = if (fig == "FIG.019") "冈下肌 · 小圆肌" else "三角肌后束 · 冈下肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -65f,
                peakAngleDeg = 12f,
                loadDirDeg = if (fig == "FIG.017") -90f else 180f,
                originX = -0.62f,
                originY = 0.25f,
                insertionFraction = 0.28f,
                resistanceTorqueNote = "重力/绳索把上臂向前内侧拉拢，对肩关节施加「水平内收 + 内旋」外力矩。",
                muscleActionNote = "三角肌后束、冈下肌与小圆肌起于肩胛冈及冈下窝、止于肱骨后外侧，收缩时把肱骨向后外方展开并外旋。",
                peakArmNote = "手臂展开至与阻力线垂直（后段顶峰附近）时，水平外展/外旋阻力臂最大，肩后束与外旋袖获得最佳顶峰张力。",
                formulaNote = "肩外旋/水平外展力学：缩短摆动惯性并稳定肩胛，使肌力尽可能转化为绕肩关节纵轴/垂直轴的旋转分力 Ft。"
            )
            "FIG.020", "FIG.021", "FIG.022", "FIG.023", "FIG.030" -> BiomechanicsSpec(
                fulcrumLabel = "膝关节",
                leverBoneLabel = if (fig == "FIG.023") "小腿（胫骨）" else "股骨（大腿）",
                loadLabel = if (fig == "FIG.023") "脚踝滚垫阻力" else "竖直重力 / 踏板反力",
                muscleLabel = if (fig == "FIG.030") "股四头肌 · 臀大肌" else "股四头肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = if (fig == "FIG.023") -85f else -14f,
                peakAngleDeg = if (fig == "FIG.023") 0f else 78f,
                loadDirDeg = -90f,
                originX = -0.18f,
                originY = 0.68f,
                insertionFraction = 0.24f,
                resistanceTorqueNote = "下蹲或坐姿腿屈伸时，重力/滚垫对膝关节施加「屈膝」外力矩，试图折叠膝关节。",
                muscleActionNote = "股四头肌经由髌骨与髌韧带止于胫骨粗隆，髌骨像滑轮一样增大了动力臂与拉力角 φ，收缩时强力产生伸膝力矩。",
                peakArmNote = if (fig == "FIG.023") "小腿抬至水平伸直位时重力阻力臂最大，股四头肌在顶峰缩短位张力最高。" else "大腿下蹲至接近水平（底端）时膝关节水平阻力臂最长，股四头肌在拉长位承受最高机械张力。",
                formulaNote = "伸膝三类杠杆：髌骨增大了股四头肌拉力角 φ，提高切向旋转分力 Ft = F_m·sinφ 的机械效率，同时分担轴向关节压应力。"
            )
            "FIG.024", "FIG.025" -> BiomechanicsSpec(
                fulcrumLabel = "膝关节",
                leverBoneLabel = "小腿（胫骨）",
                loadLabel = "后侧滚垫切向阻力",
                muscleLabel = "腘绳肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -5f,
                peakAngleDeg = -92f,
                loadDirDeg = 85f,
                originX = -0.68f,
                originY = -0.26f,
                insertionFraction = 0.25f,
                resistanceTorqueNote = "器械滚垫压在脚踝后侧并向外顶推小腿，对膝关节施加「伸膝」外力矩。",
                muscleActionNote = "腘绳肌（股二头肌、半腱肌、半膜肌）跨越膝关节后侧止于胫腓骨近端，收缩时向后拉动小腿产生屈膝力矩。",
                peakArmNote = if (fig == "FIG.025") "坐姿屈髋预先拉长腘绳肌近端，中段接近垂直滚垫阻力时阻力臂最大，全幅度张力更饱满。" else "小腿与阻力方向接近垂直（屈膝中段）时阻力臂最大，保持髋贴垫避免腰椎代偿。",
                formulaNote = "双关节肌长度-张力关系：腘绳肌同时跨髋与膝，坐姿预屈髋使其处于更优肌节长度区间，输出更高伸展张力。"
            )
            "FIG.026", "FIG.027" -> BiomechanicsSpec(
                fulcrumLabel = "跖趾关节（前脚掌支点）",
                leverBoneLabel = "足弓与跟骨杠杆",
                loadLabel = "竖直体重 / 器械负荷",
                muscleLabel = if (fig == "FIG.026") "腓肠肌 · 比目鱼肌" else "比目鱼肌",
                leverClass = "二类杠杆（省力杠杆）",
                startAngleDeg = -18f,
                peakAngleDeg = 32f,
                loadDirDeg = -90f,
                originX = 0.65f,
                originY = 0.78f,
                insertionFraction = 0.62f,
                resistanceTorqueNote = "体重/负荷经踝关节向下压迫足弓中段，试图让足背屈（脚跟下沉）。",
                muscleActionNote = "小腿三头肌经跟腱止于足后端跟骨结节，支点在前脚掌、阻力在中间、动力在后端，形成人体少见的二类省力杠杆。",
                peakArmNote = "脚掌处于水平位（底端刚发力上提）时，足弓对前脚掌支点的水平阻力臂最大，跟腱弹性势能与肌力共同爆发。",
                formulaNote = if (fig == "FIG.027") "二类杠杆（动力臂 > 阻力臂）：坐姿屈膝使双关节腓肠肌主动不足，阻力主要由单关节比目鱼肌承担。" else "二类杠杆（动力臂 > 阻力臂）：直膝位充分拉长跨越膝关节的腓肠肌，发力占比最高。"
            )
            "FIG.032" -> BiomechanicsSpec(
                fulcrumLabel = "髋关节",
                leverBoneLabel = "股骨（大腿）",
                loadLabel = "外侧挡板向内压力",
                muscleLabel = "臀中肌 · 臀小肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = 72f,
                peakAngleDeg = 22f,
                loadDirDeg = 180f,
                originX = -0.35f,
                originY = 0.52f,
                insertionFraction = 0.28f,
                resistanceTorqueNote = "器械挡板抵在大腿外侧向内推压，对髋关节产生「髋内收」外力矩。",
                muscleActionNote = "臀中肌与臀小肌起于髂骨外侧面、止于股骨大转子，收缩时向外上方牵拉股骨，直接产生髋外展力矩。",
                peakArmNote = "挡板阻力始终垂直于股骨外侧，全行程阻力臂稳定，展开至外展终末位时臀中/小肌缩短张力达到峰值。",
                formulaNote = "髋外展三类杠杆：保持骨盆中立可防止阔筋膜张肌抢发力，让切向分力 Ft 集中在臀中/小肌。"
            )
            "FIG.033", "FIG.034", "FIG.035" -> BiomechanicsSpec(
                fulcrumLabel = "肘关节",
                leverBoneLabel = "前臂（尺桡骨）",
                loadLabel = "竖直重力负荷",
                muscleLabel = if (fig == "FIG.034") "肱肌 · 肱桡肌" else "肱二头肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -82f,
                peakAngleDeg = 52f,
                loadDirDeg = -90f,
                originX = -0.16f,
                originY = 0.72f,
                insertionFraction = 0.22f,
                resistanceTorqueNote = "手握重物受竖直重力向下牵拉，对肘关节产生「伸肘」外力矩。",
                muscleActionNote = if (fig == "FIG.034") "对握位限制了肱二头肌旋后优势，使起于肱骨、止于尺骨/桡骨的肱肌与肱桡肌拉力线更顺直，主导屈肘。" else "肱二头肌起于肩胛骨、止于桡骨粗隆，前臂旋后位时肌纤维完全展开，收缩产生强力屈肘力矩。",
                peakArmNote = "当前臂弯举至水平（屈肘约 90°）时，重力阻力臂 d_R 达到 100% 最大值，同时肌肉拉力角 φ 最大、旋转分力 Ft 最高。",
                formulaNote = "肘屈经典三类杠杆：τ_肌 = F_m·r_m·sinφ = F_g·L·cosα；前臂水平（α=0°）时阻力臂与有效转矩同达峰值，底端和顶端接近竖直时显著下降。"
            )
            "FIG.036", "FIG.037" -> BiomechanicsSpec(
                fulcrumLabel = "肘关节",
                leverBoneLabel = "前臂（尺桡骨）",
                loadLabel = if (fig == "FIG.036") "上方绳索拉力" else "竖直重力（哑铃）",
                muscleLabel = "肱三头肌",
                leverClass = "一类杠杆（支点在中间）",
                startAngleDeg = if (fig == "FIG.036") 35f else -65f,
                peakAngleDeg = if (fig == "FIG.036") -78f else 75f,
                loadDirDeg = if (fig == "FIG.036") 90f else -90f,
                originX = -0.20f,
                originY = 0.66f,
                insertionFraction = 0.18f,
                resistanceTorqueNote = if (fig == "FIG.036") "上方绳索把前臂向上拉起，对肘关节施加「屈肘」外力矩。" else "过顶位哑铃重力把前臂向脑后折叠，对肘关节施加「屈肘」外力矩。",
                muscleActionNote = "肱三头肌跨过肘关节后方止于尺骨鹰嘴，收缩时向后上方拉动鹰嘴杠杆，撬动前臂伸直对抗屈肘力矩。",
                peakArmNote = if (fig == "FIG.036") "前臂压至水平位（屈肘约 90°）时相对竖直绳索的阻力臂最大，三头肌外侧头与内侧头输出峰值转矩。" else "举臂过顶先充分拉长双关节肱三头肌长头，前臂接近水平时阻力臂最大，对长头刺激最深。",
                formulaNote = "伸肘一类杠杆：肘关节为支点，肱三头肌拉力作用在尺骨鹰嘴（支点后方），前臂手部承受阻力（支点前方）。"
            )
            "FIG.038", "FIG.039" -> BiomechanicsSpec(
                fulcrumLabel = "腰胸椎弯曲轴",
                leverBoneLabel = "胸廓（上躯干）",
                loadLabel = if (fig == "FIG.038") "上身重力" else "上方绳索拉力",
                muscleLabel = "腹直肌",
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = if (fig == "FIG.038") 4f else 68f,
                peakAngleDeg = if (fig == "FIG.038") 42f else 18f,
                loadDirDeg = if (fig == "FIG.038") -90f else 115f,
                originX = -0.10f,
                originY = -0.58f,
                insertionFraction = 0.45f,
                resistanceTorqueNote = "重力/绳索试图将胸廓向后展开拉平，对胸腰椎施加「脊柱伸展」外力矩。",
                muscleActionNote = "腹直肌起于耻骨联合、止于第 5–7 肋软骨与剑突，肌纤维竖直走行于躯干前壁，收缩时拉近胸廓与骨盆使脊柱屈曲。",
                peakArmNote = if (fig == "FIG.038") "肩胛刚离地、上躯干仍接近水平时重力臂最长，腹直肌张力最大；继续坐直后阻力臂反而迅速变小并转由髂腰肌主导。" else "跪姿绳索卷腹在含胸下压接近水平时与绳索夹角接近 90°，全幅度保持高张力。",
                formulaNote = "脊柱屈曲力学：固定骨盆不动、只做胸廓向骨盆卷曲，才能把力矩锁在腹直肌而非髋屈肌（腰大肌）。"
            )
            "FIG.040" -> BiomechanicsSpec(
                fulcrumLabel = "脊柱纵轴",
                leverBoneLabel = "胸廓与肩带杠杆",
                loadLabel = "侧方绳索水平拉力",
                muscleLabel = "腹外斜肌 · 腹内斜肌",
                leverClass = "三类杠杆（旋转杠杆）",
                startAngleDeg = -32f,
                peakAngleDeg = 42f,
                loadDirDeg = -170f,
                originX = -0.42f,
                originY = -0.45f,
                insertionFraction = 0.48f,
                resistanceTorqueNote = "侧方绳索产生绕脊柱纵轴的「反向扭转」外力矩，试图把胸廓拉回起始侧。",
                muscleActionNote = "对侧腹外斜肌与同侧腹内斜肌呈斜向交叉分布于腹壁，协同收缩产生绕脊柱纵轴的旋转转矩。",
                peakArmNote = "双臂与绳索接近 90°（躯干转至中段）时水平阻力臂最长，腹斜肌输出最大抗旋转与主动旋转转矩。",
                formulaNote = "脊柱轴向旋转力学：锁定骨盆稳定作为远端支点，手臂仅做刚性连杆传递绳索力臂至胸廓。"
            )
            else -> BiomechanicsSpec(
                fulcrumLabel = joint.ifBlank { "主活动关节" },
                leverBoneLabel = "活动骨段杠杆",
                loadLabel = "外部阻力方向",
                muscleLabel = m,
                leverClass = "三类杠杆（速度杠杆）",
                startAngleDeg = -65f,
                peakAngleDeg = 35f,
                loadDirDeg = -90f,
                originX = -0.28f,
                originY = 0.62f,
                insertionFraction = 0.28f,
                resistanceTorqueNote = "外部阻力对${joint.ifBlank { "目标关节" }}产生反向转动外力矩。",
                muscleActionNote = "${m}跨越目标关节，收缩时拉近起止点，沿「${direction.ifBlank { joint }}」方向产生对抗转矩。",
                peakArmNote = "当活动骨段转动至与阻力方向接近垂直（90°）时，阻力臂 d_R 达到最大，${m}受力最集中。",
                formulaNote = "运动解剖学基础力矩关系：τ_肌 = F_m · r_m · sinφ ≥ τ_阻 = F_R · d_R。"
            )
        }
    }
}

data class AnalyzedExercise(
    val id:String,
    val name:String,
    val en:String,
    val region:String,
    val joint:String,
    val direction:String,
    val refFig:String,
    val primeZh:List<String>,
    val synergistZh:List<String>,
    val stabilizerZh:List<String>,
    val compensationZh:List<String>,
    val biomechanics:BiomechanicsSpec,
    val steps:List<LessonStep>,
    val cues:List<String>,
    val citations:List<Proof>,
    val createdAt:Long = System.currentTimeMillis()
)

object AnalyzedExerciseCodec {
    private fun JSONArray.toStrings():List<String> = List(length()) { optString(it) }.filter { it.isNotBlank() }

    fun encodeSpec(s:BiomechanicsSpec):JSONObject = JSONObject()
        .put("fulcrumLabel", s.fulcrumLabel)
        .put("leverBoneLabel", s.leverBoneLabel)
        .put("loadLabel", s.loadLabel)
        .put("muscleLabel", s.muscleLabel)
        .put("leverClass", s.leverClass)
        .put("startAngleDeg", s.startAngleDeg.toDouble())
        .put("peakAngleDeg", s.peakAngleDeg.toDouble())
        .put("loadDirDeg", s.loadDirDeg.toDouble())
        .put("originX", s.originX.toDouble())
        .put("originY", s.originY.toDouble())
        .put("insertionFraction", s.insertionFraction.toDouble())
        .put("resistanceTorqueNote", s.resistanceTorqueNote)
        .put("muscleActionNote", s.muscleActionNote)
        .put("peakArmNote", s.peakArmNote)
        .put("formulaNote", s.formulaNote)

    fun decodeSpec(o:JSONObject, fallbackName:String, joint:String, direction:String, prime:String):BiomechanicsSpec {
        val fb = BiomechanicsCatalog.forExercise("", fallbackName, joint, direction, prime)
        return BiomechanicsSpec(
            fulcrumLabel = o.optString("fulcrumLabel").ifBlank { fb.fulcrumLabel },
            leverBoneLabel = o.optString("leverBoneLabel").ifBlank { fb.leverBoneLabel },
            loadLabel = o.optString("loadLabel").ifBlank { fb.loadLabel },
            muscleLabel = o.optString("muscleLabel").ifBlank { prime.ifBlank { fb.muscleLabel } },
            leverClass = o.optString("leverClass").ifBlank { fb.leverClass },
            startAngleDeg = o.optDouble("startAngleDeg", fb.startAngleDeg.toDouble()).toFloat(),
            peakAngleDeg = o.optDouble("peakAngleDeg", fb.peakAngleDeg.toDouble()).toFloat(),
            loadDirDeg = o.optDouble("loadDirDeg", fb.loadDirDeg.toDouble()).toFloat(),
            originX = o.optDouble("originX", fb.originX.toDouble()).toFloat(),
            originY = o.optDouble("originY", fb.originY.toDouble()).toFloat(),
            insertionFraction = o.optDouble("insertionFraction", fb.insertionFraction.toDouble()).toFloat().coerceIn(0.14f, 0.62f),
            resistanceTorqueNote = o.optString("resistanceTorqueNote").ifBlank { fb.resistanceTorqueNote },
            muscleActionNote = o.optString("muscleActionNote").ifBlank { fb.muscleActionNote },
            peakArmNote = o.optString("peakArmNote").ifBlank { fb.peakArmNote },
            formulaNote = o.optString("formulaNote").ifBlank { fb.formulaNote }
        )
    }

    fun encode(a:AnalyzedExercise):JSONObject = JSONObject()
        .put("id", a.id)
        .put("name", a.name)
        .put("en", a.en)
        .put("region", a.region)
        .put("joint", a.joint)
        .put("direction", a.direction)
        .put("refFig", a.refFig)
        .put("primeZh", JSONArray(a.primeZh))
        .put("synergistZh", JSONArray(a.synergistZh))
        .put("stabilizerZh", JSONArray(a.stabilizerZh))
        .put("compensationZh", JSONArray(a.compensationZh))
        .put("biomechanics", encodeSpec(a.biomechanics))
        .put("steps", JSONArray(a.steps.map { JSONObject().put("title", it.title).put("body", it.body) }))
        .put("cues", JSONArray(a.cues))
        .put("citations", JSONArray(a.citations.map { JSONObject().put("key", it.key).put("page", it.page).put("excerpt", it.excerpt) }))
        .put("createdAt", a.createdAt)

    fun decode(o:JSONObject):AnalyzedExercise {
        val name = o.optString("name").ifBlank { "自定义动作" }
        val joint = o.optString("joint").ifBlank { "主活动关节" }
        val direction = o.optString("direction").ifBlank { joint }
        val primeZh = o.optJSONArray("primeZh")?.toStrings().orEmpty()
        val stepsArr = o.optJSONArray("steps")
        val steps = if (stepsArr != null) List(stepsArr.length()) { i ->
            val so = stepsArr.getJSONObject(i)
            LessonStep(so.optString("title", "步骤${i + 1}"), so.optString("body"))
        }.filter { it.body.isNotBlank() } else emptyList()
        val citsArr = o.optJSONArray("citations")
        val citations = if (citsArr != null) List(citsArr.length()) { i ->
            val co = citsArr.getJSONObject(i)
            Proof(co.optString("key", joint), co.optString("page", "AI"), co.optString("excerpt"))
        }.filter { it.excerpt.isNotBlank() } else emptyList()
        val bioObj = o.optJSONObject("biomechanics") ?: JSONObject()
        return AnalyzedExercise(
            id = o.optString("id").ifBlank { "AI." + System.currentTimeMillis() },
            name = name,
            en = o.optString("en").ifBlank { name },
            region = o.optString("region").ifBlank { "背" },
            joint = joint,
            direction = direction,
            refFig = o.optString("refFig").ifBlank { "FIG.001" },
            primeZh = primeZh,
            synergistZh = o.optJSONArray("synergistZh")?.toStrings().orEmpty(),
            stabilizerZh = o.optJSONArray("stabilizerZh")?.toStrings().orEmpty(),
            compensationZh = o.optJSONArray("compensationZh")?.toStrings().orEmpty(),
            biomechanics = decodeSpec(bioObj, name, joint, direction, primeZh.joinToString(" · ")),
            steps = steps.ifEmpty {
                listOf(
                    LessonStep("起姿", "稳定核心与支点关节，让目标肌处于自然预拉长位。"),
                    LessonStep("发力", "沿「$direction」方向平稳推进，专注感受目标肌缩短。"),
                    LessonStep("还原", "控制离心回放，保持肌肉持续张力。")
                )
            },
            cues = o.optJSONArray("cues")?.toStrings().orEmpty().ifEmpty { listOf("控制节奏，先稳定支点再发力", "顶峰短停感受收缩", "离心慢放不卸力") },
            citations = citations,
            createdAt = o.optLong("createdAt", System.currentTimeMillis())
        )
    }

    fun encodeList(list:List<AnalyzedExercise>):String = JSONArray(list.map(::encode)).toString()

    fun decodeList(raw:String):List<AnalyzedExercise> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { decode(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}

fun AnalyzedExercise.toExercise(catalog:Catalog):Exercise {
    val ref = catalog.exercises.find { it.fig == refFig } ?: catalog.exercises.first()
    fun matchIds(sex:String, names:List<String>, fallback:List<Int>):List<Int> {
        if (names.isEmpty()) return fallback
        val nodes = catalog.nodes.getValue(sex)
        val matched = nodes.values.filter { n ->
            names.any { q -> n.zh.contains(q) || q.contains(n.zh) || aliasExpand(q).any { n.zh.contains(it) } }
        }.map { it.id }.distinct()
        return if (matched.isNotEmpty()) matched else fallback
    }
    val mappedRoles = catalog.nodes.keys.associateWith { sex ->
        val refRole = ref.roles.getValue(sex)
        val primeIds = matchIds(sex, primeZh, refRole.prime)
        val synIds = matchIds(sex, synergistZh, refRole.synergist).filterNot { it in primeIds }
        val stabIds = matchIds(sex, stabilizerZh, refRole.stabilizer).filterNot { it in primeIds || it in synIds }
        val compIds = matchIds(sex, compensationZh, refRole.compensation).filterNot { it in primeIds }
        refRole.copy(
            prime = primeIds,
            synergist = synIds.ifEmpty { refRole.synergist },
            stabilizer = stabIds.ifEmpty { refRole.stabilizer },
            compensation = compIds.ifEmpty { refRole.compensation }
        )
    }
    val safeCues = (cues + ref.verified).distinct().take(3)
    val safeProofs = citations.ifEmpty { ref.proofs }
    val defaultFault = Fault(
        label = "代偿发力",
        why = biomechanics.resistanceTorqueNote + " 若支点失稳，容易由 " + (compensationZh.firstOrNull() ?: "周边肌群") + " 抢先代偿。",
        cue = safeCues.first(),
        check = "观察活动关节轨迹是否稳定，目标肌是否先产生收缩感。",
        muscles = compensationZh.ifEmpty { ref.lesson.faults.first().muscles },
        proof = safeProofs.first()
    )
    val reading = Reading(
        source = "AI 解剖与生物力学拆解",
        section = joint,
        locator = "参考 ${ref.zh}",
        scope = "结合解剖起止点与教材检索生成，3D 演示采用最接近关节运动「${ref.zh}」示意。",
        summary = biomechanics.muscleActionNote,
        anchor = id
    )
    val lesson = Lesson(
        setup = steps.firstOrNull()?.body ?: ref.lesson.setup,
        move = steps.getOrNull(1)?.body ?: ref.lesson.move,
        reason = biomechanics.muscleActionNote,
        variation = biomechanics.peakArmNote,
        question = "发力过程中，是否感觉目标肌比周边部位更先收缩吃力？",
        change = safeCues.first(),
        stable = "发力节奏稳定，可继续保持当前动作轨迹与离心控制。",
        warmup = "先做 1–2 组轻重量体会起止点拉近路线。",
        cycle = biomechanics.resistanceTorqueNote + biomechanics.muscleActionNote,
        mistake = defaultFault.why,
        check = defaultFault.check,
        reading = reading,
        progression = ref.lesson.progression,
        steps = steps,
        faults = listOf(defaultFault)
    )
    return Exercise(
        fig = id,
        zh = name,
        en = en,
        region = region,
        joint = joint,
        page = safeProofs.first().page,
        error = defaultFault.why,
        roles = mappedRoles,
        direction = direction,
        verified = safeCues,
        proofs = safeProofs,
        lesson = lesson,
        motion = ref.motion,
        motionFig = ref.fig,
        biomechanics = biomechanics,
        isCustomAi = true
    )
}

private fun aliasExpand(name:String):List<String> = when {
    name.contains("上斜方") -> listOf("斜方肌降部")
    name.contains("中斜方") -> listOf("斜方肌横部")
    name.contains("下斜方") -> listOf("斜方肌升部")
    name.contains("三角肌前束") || name.contains("前束") -> listOf("三角肌锁骨部")
    name.contains("三角肌中束") || name.contains("中束") -> listOf("三角肌肩峰部")
    name.contains("三角肌后束") || name.contains("后束") -> listOf("三角肌肩胛冈部")
    name.contains("股四头") -> listOf("股直肌", "股外侧肌", "股内侧肌", "股中间肌")
    name.contains("腘绳肌") -> listOf("半腱肌", "半膜肌", "股二头肌")
    name.contains("竖脊肌") -> listOf("胸最长肌", "腰髂肋肌", "胸棘肌")
    else -> emptyList()
}
