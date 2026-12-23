# ZaneWorkOut · Go + Gin + PostgreSQL (pgvector) 后端

线上服务使用 **Go 1.22 + Gin + PostgreSQL 16 (`pgvector` + `pg_trgm` + `tsvector`)**，默认接入 **DeepSeek (`deepseek-chat`)**。
离线 PDF/EPUB 解析和扫描件 OCR 继续复用仓库里的 `backend/app/ingest`，避免重复 OCR。

## 目录

- `migrations/001_init.sql`：知识库表（`books`, `chunks`）、训练持久化表（`workout_sessions`, `workout_exercise_items`, `workout_set_logs`, `exercise_personal_notes`）与 `coach_logs`
- `cmd/server`：HTTP API 服务（`systemd` 常驻）
- `cmd/import-books`：将 `tools/export_books_for_pg.py` 导出的 `.jsonl.gz` 批量导入 PostgreSQL 并构建 HNSW 向量索引
- `internal/rag`：双语概念向量（640 维 `pgvector`）+ GIN `tsvector` + `pg_trgm` RRF 混合检索
- `internal/llm`：DeepSeek OpenAI 兼容客户端（严格 `cited_chunk_ids` 引文防幻觉校验）
- `internal/workout`：每日训练计划 CRUD、LWW 双向同步与近 N 天训练摘要（可注入 AI 问答上下文）

## 云服务器配置 DeepSeek API Key

SSH 登录 `43.143.81.125` 后编辑 `/opt/zaneworkout/.env`，填入 `DEEPSEEK_API_KEY=...` 并重启服务：

```bash
sudo sed -i 's/^DEEPSEEK_API_KEY=.*/DEEPSEEK_API_KEY=你的密钥/' /opt/zaneworkout/.env
sudo systemctl restart zaneworkout
```

查看运行状态与日志：

```bash
sudo systemctl status zaneworkout
sudo journalctl -u zaneworkout -n 50 --no-pager
```

## 后续新增书籍（免重跑旧书 OCR）

1. 将合法获取的新 PDF / EPUB 放到本地 `D:\ProgramData\ZaneWorkOut\` 根目录；
2. 本地执行增量入库与导出：
   ```powershell
   $env:PYTHONUTF8 = "1"
   backend\.venv\Scripts\python.exe -m app.ingest --workers 3
   backend\.venv\Scripts\python.exe tools\export_books_for_pg.py
   ```
3. 上传导出文件并在服务器增量导入：
   ```powershell
   scp backend-go\data\library_export.jsonl.gz 43.143.81.125:/opt/zaneworkout/data/
   ssh 43.143.81.125 "/opt/zaneworkout/bin/import-books -file /opt/zaneworkout/data/library_export.jsonl.gz -assets /opt/zaneworkout/assets"
   ```

## 主要接口

所有接口（当配置了 `SERVICE_TOKEN` 时）需携带请求头 `X-Service-Token`。

- `GET /health`：书库统计、数据库类型、模型配置状态
- `GET /v1/knowledge/search?q=...&limit=6`：混合检索原文片段
- `POST /v1/diagnose` / `POST /v1/followup`：兼容 Android 客户端的动作观察纠偏（带安全红线）
- `POST /v1/rag/ask`：全书 RAG 自由问答（可选结合近 28 天训练摘要 + 严格校验原书引文）
- `GET / PUT / DELETE /v1/workout/sessions/:date`：按日训练记录 CRUD
- `GET / PUT /v1/workout/notes/:fig`：动作个人发力口令
- `POST /v1/workout/sync`：LWW 双向同步
- `GET /v1/workout/summary?days=28`：训练汇总与 AI 上下文摘要
