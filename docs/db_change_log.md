# 数据库变更日志

## 2026-12-09 - 抽取结果结构与证据关联

- `extract_result` 从平铺字段改为规范结构：`field_key` 重命名为 `schema_path` 并扩展长度，`field_value` 重命名为 `value_json` 并转为 JSONB，新增 `instance_path` 和 `status`。
- `document_id` 改为可空，用于 `NOT_FOUND` 等没有来源文档的结果。
- 新增 `extract_result_evidence` 保存一个结果对应的多个证据块；旧的 `evidence_block_id` 数据会先迁入新表再删除列。
- 新增 `(task_id, schema_path, instance_path)` 唯一索引，保证同一任务同一字段路径只保留一条结果。
- `extract_schema` 新增 `(dept_id, name)` 唯一索引，避免部门内 Schema 重名。
- 迁移脚本：`sql/05_extract_result_and_evidence.sql`

## 2026-12-03 - 解析块源位置元数据

- `document_block` 新增可空 `source_location JSONB`，保存解析块在源文件中的位置：PDF 页码、DOCX 段落/表格行范围、Excel sheet 与行列范围、纯文本段落序号。
- 该字段只在新解析块写入时生成；历史解析块保持为空，需要重新解析后获得定位能力。
- 迁移脚本：`sql/04_document_block_source_location.sql`

## 2026-12-02 - 任务类型与名称字段调整

- 任务类型由 `EXTRACT`/`FILL` 合并为 `EXTRACT_FILL`，保留 `EDIT_DOC`；更新 `chk_task_type`，目标库无业务数据，无需转换存量行。
- `task` 直接增加非空 `task_name` 和可空 `description`；目标库无业务数据，无需回填名称。
- 删除用于持久化任务物理导出物的 `result_doc_id` 外键及字段；保留 `result_editable_doc_id`。
- 同一脚本还包含 `NEEDS_RERUN` 状态约束和 `document_block.embedding` 的 1024 维调整。
- 迁移脚本：`sql/03_document_and_task_migration.sql`

## 2026-11-30 - pgvector Embedding 维度调整

- `document_block.embedding` 从 `vector(1536)` 调整为 `vector(1024)`，并按新维度重建 HNSW 余弦索引。
- 迁移时清空旧向量，避免将旧模型向量误用于新模型；现有文档需要重新向量化。
- 迁移脚本：`sql/03_document_and_task_migration.sql`

## 2026-11-28 - 文件版本追加与任务失效

- `task.status` 增加 `NEEDS_RERUN`，用于标记依赖旧版本且需重新执行的任务。
- 结果有效性统一由所属任务状态判断，不为 `extract_result` 单独增加有效性字段；版本追加后保留历史产物关联以供追溯。
- 版本追加只使用用户指定的 `documentId`，不基于 SHA-256 自动判断文件归属。
- 迁移脚本：`sql/03_document_and_task_migration.sql`

## 2026-11-23 - 部门内文件 SHA-256 去重约束

- 为 `document_version` 增加 `dept_id` 字段，并通过外键关联 `sys_dept.id`。
- 创建部分唯一索引 `uk_document_version_dept_sha256_current`，约束同一部门的当前版本不能重复保存相同 SHA-256。
- 不同部门允许保存相同 SHA-256 的文件。
- 新增查询索引 `idx_document_version_dept_sha256`，用于部门内去重查询。
- 迁移脚本：`sql/02_document_dedup_and_manual_email_import.sql`

## 2026-11-25 - 手动邮件发现与附件选择导入

- `dept_email_config` 增加 `uid_validity`，与 `last_uid` 一起跟踪 IMAP INBOX 游标；迁移时重置旧自动拉取游标，以便建立新邮件元信息记录。
- 新增 `email_message` 保存邮件元信息、正文和处理状态，按邮箱配置、UIDVALIDITY、邮件 UID 保证幂等。
- 新增 `email_attachment` 保存附件元信息、MIME 部件标识、逐附件状态及导入后的 `document_version_id`。
- 新流程发现邮件时只写入邮件和附件元数据；用户选择后才读取附件内容、上传 MinIO 并创建 `document`、`document_version`。
- 旧 `email_pending` 表保留以避免破坏已初始化数据库，但新邮件代码不再使用。
- 迁移脚本：`sql/02_document_dedup_and_manual_email_import.sql`
