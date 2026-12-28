# ZaneWorkOut · 动作解剖库

0.13 · Android 8.0 及以上，arm64-v8a 或 x86_64，OpenGL ES 3.0。训练记录、动作教学与 16 张高清拉伸示范图可 100% 离线使用；远程 AI 纠偏支持 3D 多点标注 + 9 本教材 RAG + DeepSeek 联网搜索。

## 0.13 自由训练与组间提醒

- 首页点「立即开始锻炼」，选动作直接记录，默认 3 组。「结束本动作」可以收起末尾未填写的空组。做完后可以再来一组、添加下个动作，或点「结束训练」看拉伸。未结束的记录保存在本地。
- 训练卡和历史明细按正式组序号对照同一动作上一次的成绩。热身组不占序号，漏记的组留空。首页、日历和趋势统计已完成的正式组，备份保留原有累计重量字段。
- 勾选正式组后进入组间休息。点计时胶囊切换 60、90、120、180 秒。需要切到其他应用时，可在组间点「开启休息通知」。点提醒回到对应动作，结束训练会取消提醒。系统省电限制可能造成延迟。
- Room 升级至 v5，增加自由训练结束标记。旧版自由训练没有这个标记，升级后当天可手动结束。

## 0.12 今日训练提速、高清拉伸图与两步 AI 纠偏

- **今日训练提速**：全部动作保持展开，但未编辑组采用轻量化静态数字槽（点按单组才挂载 `BasicTextField` 与微调条），缓存历史记录、个人课表与拉伸映射，并开启 R8 Release 优化（复用 debug 签名，无损覆盖升级保留 Room 记录）。
- **清理热身图解**：移除「热身图解」按钮及 80 张 `assets/warmup/*.webp`，仅保留点组号胶囊切换 `W` 热身组的能力。
- **今日拉伸图文改版**：由 `tools/stretch_plates.py` 从《拉伸合集》PDF 第 2–17 页裁切 16 张高清 WebP（S01–S16，总计约 547 KB），移除 PDF 外的 S17–S19，详情页彻底去掉 3D 模型和倒计时并支持点图双指缩放。
- **两步向导 AI 纠偏**：第 1 步全屏 3D 多选标注「发力/代偿」或「紧绷/不适」（支持剥离浅层），第 2 步补充感受/语音与 DeepSeek 联网开关；结果页实现分级安全响应、生物力学归因、具体微调与教材/联网双栏出处。

## 0.11 动作要点与常见错误

40 个动作按练习顺序整理为 173 步，卧推 8 步。点标题扩大抽屉。「易错点」列出纠正口令，选中一项可查看动作原理、调整和复查，也可从「常见错误」直接打开。95 项偏差可带入纠偏，支持离线查阅。点「改为整组自查」可退出单项检查。

对照肌按所选问题切换，用于说明可能的运动机制。仅凭局部酸胀无法确定代偿。对器械设置、力线和支撑等问题，只显示有依据的参与肌。教材页用于核实关节功能及训练原则，具体调整属于教学应用。相关研究包括[卧推技术与肩部负荷](https://doi.org/10.3389/fphys.2024.1393235)和[深蹲生物力学](https://pmc.ncbi.nlm.nih.gov/articles/PMC10987311/)。

编辑 `tools/howto.txt` 时，每个动作单独一段，首行为动作名。操作行用 `标题|操作和自检`，错误行用 `!表现|原因|口令|复查|对照肌|关节动作`。对照肌用英文逗号分隔，无对应肌肉时填 `-`。关节动作用 `joint_muscles.json` 的条目名。重建步骤见下方 0.9 说明。

教学思路参考好人松松[卧推时大臂的运动方向](https://www.bilibili.com/video/BV1YgcdeqE7y/?t=2918)、[蝴蝶机夹胸时的肘角和肩胛](https://www.bilibili.com/video/BV1YgcdeqE7y/?t=2304)、[划船时的肩胛运动](https://www.bilibili.com/video/BV1jEnuz9ESc/?t=3031)和[握距与划船方向](https://www.bilibili.com/video/BV1jEnuz9ESc/?t=4817)。工作区文字稿是自动转录，供定位和归纳使用。

卧推的摆位、挂钩、保护杆、握法和回架另参考 [Barbell Medicine](https://www.barbellmedicine.com/blog/how-to-bench-press/)、[StrongLifts](https://stronglifts.com/bench-press/) 和 [SPC Performance Lab](https://www.spcperformancelab.com.au/guides/powerlifting-guide-how-to-bench-press/)。轻掰杠是辅助理解上臂方向的可选提示。另参考 [ACE 高位下拉](https://www.acefitness.org/resources/everyone/exercise-library/158/seated-lat-pulldown/)、[ACE 腿举](https://www.acefitness.org/resources/everyone/exercise-library/154/seated-leg-press/) 和 [NSCA 罗马尼亚硬拉](https://www.nsca.com/education/articles/kinetic-select/romanian-deadlift-rdl/)。现场器械的锁扣以实际机型为准。

## 0.9 新手动作讲解

- 「准备、做一次、看哪里」对应起始位置、完整动作和复查标准。结合下方 3D 起点与发力位、关节原理和自查结果，判断下一组需要调整的细节。「常见错误」也能直接看到错误原因与纠正方法。
- 教材要旨是编辑转述。书中举例注明原动作，其他条目说明适用原理。「什么时候增加难度」中的卧推是渐进抗阻示例，具体动作的操作提示和进阶判断由编辑整理。PDF 页按文件中的顺序从 1 开始，解剖附录单独使用印刷页。
- 重新生成需先有本机书库 `backend/data/library.sqlite`。运行 `tools/.venv/Scripts/python.exe tools/lessons.py` 会读取 `tools/beginner.txt` 和 `tools/lesson_books.txt`，按书名、页码和文本定位片段，缺失或章节冲突时停止。再运行字体子集脚本和 `tools/check.py`。
- [本机 DeepSeek 调试](../backend/README.md) 使用后端会话密钥。手动输入的模型密钥只保留到应用进程退出，旧版本保存的模型密钥会清除。向远程后端发模型密钥须使用 HTTPS，本机 USB 转发可用 127.0.0.1。服务令牌与模型密钥是不同的凭据。

## 0.8 动作教学、个人课表和热身

- 动作要点先给准备、发力与复查，再对照 3D 起点和发力位。可展开变式说明或点主练肌。自查选项可带入纠偏，未观察到偏差时优先解释稳定用力。教学文字由编辑按动作整理，附录引用仅用于核对关节与肌肉关系。
- 在课表的训练日旁点「编辑」，调整下轮安排。开始后点「调整计划」，可选择只改今天，或同时记入该课表对应的训练日。课表保存动作顺序、正式组数、目标次数，热身组和实际成绩只存在训练日里。编辑已调整的课表可恢复原安排。个人课表随本地 JSON 备份导入导出，远程训练日志同步不包含个人课表。
- 在动作记录旁点「热身图解」。对照图取自本项目男女 3D 动作的起点与发力位，轻量预演可能用徒手或辅助版本。一般热身时长参考 [Mayo Clinic](https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/weight-training/art-20045842)，专项预演参考 [ACE](https://www.acefitness.org/resources/everyone/blog/5779/the-common-mistakes-people-make-when-warming-up/)。各动作步骤由编辑整理。
- 重建教学数据时在根目录运行 `tools\.venv\Scripts\python.exe tools/lessons.py`，再运行 `tools\.venv\Scripts\python.exe tools/fonts.py`。若已重建播放模型，分别执行 `node tools/review-motions.mjs Male --warmup` 与 `node tools/review-motions.mjs Female --warmup` 生成图解。

## 构建

已生成的模型和索引在 app/src/main/assets。使用 JDK 21、SDK 36 和 Gradle Wrapper。在项目根目录打开 PowerShell。

```powershell
$env:JAVA_HOME = 'D:\APP\jdk-21'
$env:ANDROID_HOME = 'D:\APP\Android\Sdk'
Set-Location android
.\gradlew.bat assembleDebug
& "$env:ANDROID_HOME\platform-tools\adb.exe" devices
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat :app:connectedDebugAndroidTest
```

只有一个目标设备时可以直接运行以上命令。多个设备时为 adb 指定 -s。首次解析 Gradle 依赖需要网络。本机缓存已支持 --offline。

## 0.3 离线训练

1. 今日训练选择一套课表和某个训练日，也可直接添加动作。按本地日历日期记账，每天一份可编辑清单。下次选同一课表时，最近有完成组就推荐下一个训练日，未完成则保留当天次序。休息日无需打卡。
2. 点「替换」先看主练肌肉有重合的动作，没有重合时看同部位备选。点标题可收起记录。清空或重选整天计划会先提示覆盖范围。
3. 输入负重与次数，自重训练可填 0 kg。只有勾选的正式组计入组数。灰字优先沿用本次前一正式组，其次为计划配重、上次同组记录。
4. 训练前按清单预览，首个勾选后只按已完成动作的主练肌和协同肌匹配拉伸。按负荷涉及的肌群去重，拉伸抽屉显示目标肌群和文字姿势，部分可换另一种姿势。绿色模型展示肌肉位置。
5. 我的页按月查看正式组数和每组记录，切换默认模型，通过 Android 文件选择器导出 JSON。备份包含未完成组，文件为明文。当前支持导出，未提供导入恢复界面。
6. Room 数据库 training.db 包括模板、模板日、动作、拉伸、训练日、动作行、组记录、个人口令。当天变更按顺序在后台事务内写入。v0.2 偏好和口令继续保留，口令同步至 Room。升级用同一签名覆盖安装，勿卸载。

### 课表与拉伸来源

- 健身 Excel 超级套表第 21–24 张编号表提供健身房三分化、肩单练四分化、手臂单练四分化、居家三分化。选择对应动作库中可用的候选动作，个别器械或动作采用近似版本。上下肢和五分化由同一候选集重排，标注为编辑组合。训练表不区分增肌或减脂专用版本。
- 组数为课表内同一部位下多个候选项的总量。应用预设每项 3 组，次数取配重选择中的常规 8–12 次。展开「查看原表组数与出处」查看具体工作表、行号、名称和原组数。套表导入是工具链在构建时执行的，手机不解析任意 Excel。
- 拉伸合集第 1 页是封面，第 2–17 页逐页视觉转录到 tools/stretch_notes.txt，采用初级时长与重复次数。姿势说明采用简写，另补充 [NHS 臀部](https://www.nhs.uk/live-well/exercise/how-to-stretch-after-exercising/)、[ACE 腹部](https://www.acefitness.org/resources/everyone/exercise-library/16/cobra/)及 [Royal Marsden 侧伸](https://patientinfolibrary.royalmarsden.nhs.uk/sites/default/files/documents/RS-1554-02.pdf#page=19)。补充项次数和侧伸时长为编辑默认值。
- 运动角色与拉长目标按同一性别的节点相交。关节附录页码仅供对照肌肉参与的关节活动，姿势、时长和个体适用性并非出自该附录。关联表以已收录肌肉为限，无法覆盖动作涉及的每一束肌肉。

## 0.2 组间使用

- 支持搜索「练背」「RDL」「二头」「胸肌」「腿后侧」「高位下拉耸肩」等口语词。肌肉按主练、协同、稳定排序，仅可能代偿的匹配单独收起。返回详情上级保留筛选和列表位置。
- 高位下拉、杠铃卧推和罗马尼亚硬拉提供起止姿势简图、按感受选择的短提示和自检问题。其他 37 个动作各有一条常见错误。选择「记住这条」或编辑个人口令后，下次在动作要点首行读取。每个动作保存一条。最近三个动作、收藏、模型选择及口令只写入本机 SharedPreferences。卸载或清除应用数据会丢失这些内容。
- 「转面」旋转半周。轻点模型显示引线，点名称查看详解。对照时点两列分别聚焦。卷腹默认透视腹直肌鞘，可手动关闭。角度展开后仅显示单关节参考。
- 提示和图示由编辑整理，动作参考 [ACE 高位下拉](https://www.acefitness.org/resources/everyone/exercise-library/158/seated-lat-pulldown/)、[ACE 卧推](https://www.acefitness.org/resources/everyone/exercise-library/5/chest-press/)、[ACE 罗马尼亚硬拉](https://www.acefitness.org/resources/pros/expert-articles/7963/what-is-the-difference-between-romanian-deadlift-vs-deadlift/)。搜索和口令编辑包含疼痛等关键词时触发保守停练提示。规则可能误判或漏判，不能用来诊断。安全信息参考 [NHS](https://www.nhs.uk/conditions/sprains-and-strains/)。
- 相机脚本生成两个性别、40 个动作、默认及错误对照共 160 组视角，以及 tools/output/visibility.json 几何投影记录。检查脚本验证角色像素计数、预设和引用。实际渲染与可辨认程度另行验收。

## 资产重建

从工作区根目录运行。原始书籍和 GLB 只读。模型按原有节点和 ID 进行 Draco 回读校验，贴图最长边 512 像素，转换为明度纹理以便按角色着色。生成的模型仅供个人本地使用。字体许可证随 APK 放在 assets/licenses。

```powershell
uv venv tools/.venv --python 3.12
uv pip install --python tools/.venv/Scripts/python.exe -r tools/requirements.txt
npm.cmd ci --prefix tools
node tools/models.mjs
tools/.venv/Scripts/python.exe tools/catalog.py
node tools/cameras.mjs
node tools/plates.mjs
tools/.venv/Scripts/python.exe tools/training.py --render
tools/.venv/Scripts/python.exe tools/fonts.py
tools/.venv/Scripts/python.exe tools/check.py
```

首次生成字体需访问 Google Fonts。改动 Kotlin 中文字串后重跑 fonts.py 补充字形。缩略图以男性几何体为索引图版，详情可切换男女。tools/output 只保存可重建数据和验收材料。

## 数据边界

- joints.txt 按《推拿按摩的解剖学基础》第 6 版附录印刷页 409–413 的图像逐栏整理，保留跨页来源。末页踇趾外展原图写为踇收肌，已在 joint_muscles.json 标记待复核。该条没有用于首批动作。
- exercises.txt 提供 40 个训练条目的人工编排。动作要点、肌肉分工和可能代偿属于编辑判断。附录只支持单关节参与肌肉对照。attachments.txt 是当前动作涉及的 51 种肌肉的起止点及功能简表。参考 [OpenStax 上肢](https://openstax.org/books/anatomy-and-physiology-2e/pages/11-5-muscles-of-the-pectoral-girdle-and-upper-limbs)、[下肢](https://openstax.org/books/anatomy-and-physiology-2e/pages/11-6-appendicular-muscles-of-the-pelvic-girdle-and-lower-limbs)及[躯干](https://openstax.org/books/anatomy-and-physiology-2e/pages/11-4-axial-muscles-of-the-abdominal-wall-and-thorax)。其余点选节点显示中英文名称和编号。
- anatomy_nodes.json 保留两套 3D 节点、556 条关节记录和 timing。exercises_v1.json 按性别关联 motionCid，角度为关节示例曲线的关键值，不代表负重动作的推荐幅度。当前无肢体动画缓冲，播放只绘制角度示意，模型保持静态。可通过 AnatomyAssetProvider 提供带独立轨道或以图版编号命名的 GLB。
- core-anatomy3d 使用 Filament 透明拾取通道，在点击像素读取可见实体。为镜像共用几何体提供独立材质。主光为方向光，补光与轮廓光为两盏远距广角聚光灯。先显示肌肉再加入骨骼。进入后台和离开详情时销毁资源。

## 真机验收

1. 飞行模式下分别搜索高位下拉、杠铃卧推、罗马尼亚硬拉。点按肌肉再点名称查看编号，点选参与肌肉列表核对焦点。常见错误中点开对照，红色表示可能代偿，绿色表示目标肌。
2. 拖动抽屉标题区在三档间切换。拖模型、双指缩放、滑动文字应独立。点倍速循环四档，点参考角度，拖时间轴查看变化。切换男女、剥离与复位后退到桌面，恢复后再次查看。
3. 运行 adb logcat -s Atlas:D 读取引擎创建或换模开始至首帧提交的毫秒数，以及连续旋转 30 个帧间隔的提交速率。静止时不持续提交。使用 adb shell dumpsys meminfo com.zane.workout 采样内存。屏幕呈现帧率及发热需要在目标手机上再测。
