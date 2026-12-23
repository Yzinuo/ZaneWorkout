# 阶段二 · 离线训练验收

2026-12-20　｜　[ZaneWorkOut 0.3 Debug APK](../tools/output/ZaneWorkOut-0.3-debug.apk)　｜　[构建和使用说明](README.md)

## 本轮结果

Android 14 API 34，720 × 1600，280 dpi，x86_64 临时模拟器，飞行模式。包名 com.zane.workout，版本号 3，支持 Android 8.0 以上 arm64-v8a、x86_64 和 OpenGL ES 3.0。未连接实体手机。

| 验收步骤 | 结果 |
| --- | --- |
| 选择训练日 | [今日训练](../tools/output/v3-start.png)进入[三分化 D1](../tools/output/v3-plan.png)，[清单](../tools/output/v3-list.png)包含四个动作，每项预设 3 组，目标 8–12 次。重选已有计划需确认 |
| 更换动作 | [相同主练肌群](../tools/output/v3-sub2.png)中将高位下拉换成杠铃俯身划船 |
| 单手记组 | 第一组填 42.5 kg 和 10 次，第二、三组直接沿用灰字勾选。[完成 3 组](../tools/output/v3-done.png)，容量 1,275 kg |
| 查解剖 | [进入 3D](../tools/output/v3-route.png)后[返回](../tools/output/v3-return.png)。两次清单截图 SHA-256 一致 |
| 自动拉伸 | [已完成动作匹配](../tools/output/v3-cards.png)显示背、肩和上臂前侧。打开[扶凳后坐伸背](../tools/output/v3-stretch.png)，绿色显示目标肌，可看要领、注意事项和来源 |
| 重启与导出 | 强制停止并[重新启动](../tools/output/v3-restart.png)后保留记录。[我的](../tools/output/v3-history.png)显示容量、月历和逐组数值。从系统文件选择器导出并回读 [JSON 样本](../tools/output/v3-backup.json)，FIG.011 三组的重量、次数、完成状态及容量一致 |
| 从动作库添加 | 从[卧推图版](../tools/output/v3-atlas.png)加入今日，[总组数从 12 增至 15](../tools/output/v3-added.png)，已完成数量和容量保持不变 |

## 工程记录

- [离线构建](../tools/output/v3-build.log)和 [3 组 Android 测试](../tools/output/v3-instrument.log)通过。覆盖动作搜索排序、角色绑定、安全提示、Room 关闭与重新读取、空白日、跨日参考组、下一训练日、取消勾选、导出结构及两套模型的拉伸映射。
- tools/check.py 通过，检查 6 套计划、23 个训练日、19 个拉伸动作、80 个动作与性别组合，以及节点交集、原始文件哈希与应用资产一致性。
- 37,988,888 字节，APK v2 签名验证通过。SHA-256 为 `828837621472AF0D8367454A2E474D1777BD02B572017F289792A860DEE5D435`。清单不含 INTERNET 权限。
- [最终包渲染采样](../tools/output/v3-runtime.log)从引擎创建到首次纹理更新，划船 2,878 ms，拉伸 3,053 ms。仍有超过 3 秒的样本。未验证实体手机速度、长时内存、发热和稳定 60 fps。

## 当前边界

- 套表由构建工具读取。四套选编和两套编辑组合可在应用中查看来源。按训练日循环，日期按设备本地时间，每日一张清单。原表总组数与软件起始组数分别标识。没有将营养方案当作独立的增肌或减脂训练表。
- 拉伸 PDF 逐页渲染并人工视觉转录。第 1 页为封面，另有 16 个姿势，外部补充 3 个。说明和肌群映射经过编辑，未做临床验证。拉伸详情的模型用于标示肌群位置。
- JSON 是明文导出，未包含导入恢复功能。纠偏速查为离线内容。远程 AI 留在阶段三。