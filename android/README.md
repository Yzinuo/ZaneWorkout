# ZaneWorkOut · 动作解剖库

0.3 进入今日训练。Android 8.0 及以上，arm64-v8a 或 x86_64，OpenGL ES 3.0。APK 无网络权限。「纠偏速查」打开动作库自带的常见错误对照。远程 AI 留在阶段三。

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
3. 输入负重与次数，勾选后才计入容量。小数重量按克累计，自重训练可用 0 kg。灰字优先取上次同动作对应的完成组，其次取本次上一完成组。直接勾选沿用参考值。修改已勾选的数字后需重新勾选。勾选不触发倒计时。
4. 训练前按清单预览，首个勾选后只按已完成动作的主练肌和协同肌匹配拉伸。按负荷涉及的肌群去重，拉伸抽屉显示目标肌群和文字姿势，部分可换另一种姿势。绿色模型展示肌肉位置。
5. 我的页按月查看容量和每组记录，切换默认模型，通过 Android 文件选择器导出 JSON。备份包含未完成组，文件为明文。当前支持导出，未提供导入恢复界面。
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
