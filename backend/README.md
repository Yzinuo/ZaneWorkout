# ZaneWorkOut 0.11 · 教材纠偏

## 临时使用 DeepSeek 调试纠偏

已有本机书库时，在项目根目录运行以下命令。第一行要求已通过 USB 调试或开启模拟器，第二行在终端隐藏输入密钥。仅连接选定设备时执行端口转发，多设备请为 adb 指定 -s。

```powershell
adb reverse tcp:18765 tcp:18765
backend/.venv/Scripts/python.exe backend/debug_deepseek.py
```

在手机「我的 → AI 与云端服务 → 高级服务器配置」把后端地址填为 `http://127.0.0.1:18765`，模型名和模型密钥留空，保存并测试。这个临时服务只监听本机回环地址，不要求服务令牌，仅适用于可信本机。结束时按 Ctrl+C 并运行 `adb reverse --remove tcp:18765`。其他端口的常规启动方式见下文。

调试服务通过 [DeepSeek 官方接口](https://api-docs.deepseek.com/zh-cn/) 使用 deepseek-flash。模型按用户反馈和教材选择候选口令，或要求停练。客户端显示的动作说明、纠错和书籍要旨由编辑整理。FastAPI 每次核对附录和对应的生理学条目，返回单独的 lesson_reference 供手机复核。模型会收到当前动作和反馈、组数摘要、候选口令、对应关节和生理学条目及教学摘要。仅查本机的选项不发起网络请求。这个 Python 服务支持动作纠偏和追问，Go 服务的全书问答、训练同步接口不在此调试服务内。

## 运行

在仓库根目录的 PowerShell 中执行。已初始化的本机可直接从入库步骤开始。重复执行入库会跳过已处理的书。

```powershell
$env:PYTHONUTF8 = "1"
uv venv --python 3.12 backend/.venv
uv pip install --python backend/.venv/Scripts/python.exe -r backend/requirements.txt
Set-Location backend
.venv/Scripts/python.exe -m app.ingest --workers 3
.venv/Scripts/python.exe -m uvicorn app.api.main:app --host 127.0.0.1 --port 8765 --no-access-log --no-proxy-headers
```

保留服务窗口。另一窗口可执行下列命令。Android 首次连接使用 USB 调试和默认地址 `http://127.0.0.1:8765`。重新连接设备后重做端口转发。

```powershell
Invoke-RestMethod http://127.0.0.1:8765/health
& 'D:/APP/Android/Sdk/platform-tools/adb.exe' reverse tcp:8765 tcp:8765
& 'D:/APP/Android/Sdk/platform-tools/adb.exe' install -r tools/output/ZaneWorkOut-0.4-debug.apk
```

在「我的 → 后端服务配置」保存并测试。进入高位下拉 → 感觉不对？AI 调 → 目标肌没感觉 → 点 3D 标痛点 → 点选靠近颈部的斜方肌降部 → 获取微调口令。展开教材依据可查第 409 页的表格转录。「试了一组 · 有感觉了」将口令保存到当前动作，可撤销。关节不适等信号会停止建议，退出后再进入为新的反馈。

## 个人配置

- 后端默认只使用本机检索。需要模型时，在 backend 目录把 .env.example 复制为 .env，填写 PROVIDER（openai / gemini / deepseek）、MODEL 和 API_KEY 并重启服务。自建兼容服务可配置 BASE_URL 为接口前缀。请求端使用 X-Model 和 X-API-Key 临时覆盖，不能修改服务端选定的供应商地址。
- 局域网访问前在 .env 设置随机 SERVICE_TOKEN，启动时把 --host 的值换成电脑的局域网 IPv4 地址。手机端填同一地址及端口和服务令牌。局域网明文 HTTP 会暴露反馈、书摘和服务令牌，优先通过 USB 转发或 HTTPS 访问。请勿将服务直接暴露到公网。手机只持久化地址和模型名。令牌及模型密钥在进程结束后需重填。
- 启用云端模型后，会将动作、选中部位、症状、文字反馈、最近训练组摘要、候选口令和相关表格转录发给配置的提供商。语音由设备上的语音识别服务处理，取决于设备支持和该服务的联网设置。「仅查本机教材」不请求后端。
- 后端先筛查风险，再检索。模型仅可选择候选口令序号或要求停止。服务端验证选择，组装固定格式的 JSON。无密钥时用本地规则选取，供应商异常时回退，缺少已核对条目时拒绝生成。手机再核对候选口令、引用和模型 ID。客户端本地速查使用内置表格。

## 资料范围与重建

- 9 本 PDF / EPUB 共 37,325 个片段。索引保留章节、PDF 文档页或 EPUB 章节文件名。附录单独使用印刷页码。健康检查里的 pages 统计有文本的页或节。扫描件 OCR 和排版转录可能有错，检索结果需对照原件。教学页另使用已核对的生理学条目，原文定位见 tools/lesson_books.txt。
- 将新的 PDF 或 EPUB 放到项目根目录后，执行 `python -m app.ingest`。全文页缓存按文件摘要区分，SQLite 中按同名书替换。更名或移除旧书不会自动清除旧索引。扫描件自动使用 RapidOCR。Windows 安装中文 OCR 语言包及 requirements-win.txt 后，可先运行 `python -m app.ingest.windows` 预缓存中国居民膳食营养素参考摄入量，再运行通用命令。
- 表格来自《推拿按摩的解剖学基础》第 6 版附录第 409–413 页。脚本按表格行归一化空格、标点和分栏。第 413 页末行踇趾外展疑似原表印刷错误，已排除。正文索引采用双语术语扩展、概念与词频哈希向量、SQLite FTS5 BM25 和 RRF，取前 6 条。动作专属的已校对表格行优先纳入，只有原文、页码、标题一致的记录可用于纠偏。
- 40 个动作的每条口令属于编辑根据关节功能推导的观察提示。教材能支持相关肌肉参与某种关节活动，不能由此判定个人代偿、训练负荷、临床问题或证明每个动作的最佳做法。体感位置仅用于提示观察方向。髋外展的两组肌肉均可参与该运动。应用中的个人笔记由用户自行保存。
- 从项目根目录依次运行 tools/catalog.py、tools/evidence.py、tools/check.py，检查原 PDF 摘要、40 个动作的主练和对照节点、模型及表格一致性。修改后重建 APK、增量入库并重启服务。脚本使用 Python 3.12，勿用 -O 禁用断言。

## 接口与回归

GET /health 返回索引统计，GET /v1/knowledge/search?q=upper%20trapezius 查询原始片段。POST /v1/diagnose 的示例请求如下。

```json
{"exercise_name":"高位下拉","sex":"Male","selected_anatomy_nodes":[1795],"symptom_tags":["目标肌没感觉"],"user_note":"","training_context":"已完成 1 组"}
```

从常见错误点「带入纠偏」时，客户端会在 `symptom_tags` 中附带一项，如 `动作偏差·手腕后折`。服务只在当前动作的离线条目中匹配标签。匹配后优先检索该关节的书页，再核对动作主关节。卧推手腕后折对应腕屈和肩水平内收。附录只列关节活动和参与肌，调整方法是教学应用。更新 `lessons.json` 后需重启正在运行的 FastAPI 服务。

POST /v1/followup 在同样的请求中增加 previous（上一轮完整响应对象）和 feedback（本轮反馈）。响应头 X-Coach-Mode 标识 local、model、fallback 或 safety。任何非空 safety_alert 优先于所有口令。

在 backend 目录执行 `.venv/Scripts/python.exe -m unittest discover -s tests -v`。测试依赖已完成的本机索引，并用模拟模型响应覆盖非法引用、停止信号和选择校验。Android 在 android 目录执行 `.\gradlew.bat assembleDebug :app:connectedDebugAndroidTest`。
