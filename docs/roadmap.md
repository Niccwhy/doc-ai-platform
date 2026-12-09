# 项目开发 Roadmap

> 编写格式：在对应任务行下方使用 `>` 引用块记录实际完成的变更及迁移脚本；代码/脚本已完成时勾选为 `[x]`，目标环境执行或端到端验收未完成时仍单独列为待验证。

## TODO

状态说明：`已完成` 表示代码或文档已实现；`待验证` 表示实现尚未通过目标环境或端到端验证；`未完成` 表示功能尚未实现；`待讨论` 表示需要先确认产品或技术决策。

### 已完成

- [x] **基础环境与鉴权**：Docker Compose 配置 PostgreSQL 和 MinIO；实现 JWT 登录、请求用户上下文、多部门访问校验和基于角色的接口限制。基础数据初始化及目标环境部署状态仍需核实。
- [x] **手动文件入库**：`POST /api/v1/documents` 支持 `SOURCE`/`TEMPLATE`、按部门 SHA-256 去重、MinIO 部门目录隔离，并在新版本入库后触发异步解析。
- [x] **文件版本追加**：支持 `NEW_DOCUMENT` 和 `NEW_VERSION`；追加时校验同部门目标文件、递增版本、保留旧文件和解析块。关联旧版本的任务会标记为 `NEEDS_RERUN`；历史产物保留，过期性按任务状态判断。
- [x] **部门标签**：使用 `sys_tag` 和 `document_tag_rel` 实现部门标签 CRUD 及文档打标，含跨部门校验和幂等关联处理。
- [x] **手动邮件发现与附件导入**：支持发现邮件、查看邮件/附件元信息、选择性导入或忽略；以 UIDVALIDITY/UID 和 MIME `part_id` 处理幂等与同名附件，导入附件可选择新建文件或追加版本。
- [x] **解析与向量化代码**：异步解析文本及 Excel 内容，切块后调用 DashScope `qwen3.7-text-embedding-flash`，按 1024 维写入 pgvector；解析、向量化和写入失败会标记版本失败。已有解析、邮件、上传和 Embedding 单元测试代码。
- [x] **RAG 向量检索基础服务**：新增任务范围内的向量检索，查询向量批量生成，按任务关联的已解析 SOURCE 文档版本执行 pgvector cosine Top-K，并返回块内容与来源位置；暂不包含混合检索、重排或 AI 查询规划。已有 Mock 单元测试。
- [x] **活文档 JSON 格式方案**：确定使用带 `schemaVersion` 的 Tiptap/ProseMirror JSON envelope；带证据文本使用自定义 `evidence` Mark，包含文档版本和解析块引用；明确节点 ID、引用校验、编辑失效及不可变版本原则。规范记录于 `docs/内部格式规范.md`；编辑器和后端服务仍待实现。
- [x] **活文档版本策略**：采用线性历史，保留 `version_no`，不增加 `parent_id`；回滚到指定版本时在事务中删除其后的版本，RERUN 成功则追加新版本，不触发回滚删除。该策略属于设计已定，代码仍待实现。
- [x] **活文档 AI 编辑补丁方案**：普通编辑与 RERUN 统一采用基于固定版本快照和规范化 `content` JSON 的 unified diff；服务端严格应用、完整校验后追加新版本。规范记录于 `docs/内部格式规范.md`；补丁应用器和 Prompt 仍待实现。
- [x] **无状态 AI Chat 基础服务**：新增 `ai.service.AiChatService`，基于 Spring AI `ChatClient` 处理单次 system/user prompt，不保存会话历史；Chat 模型名通过 `AI_DASHSCOPE_CHAT_MODEL` 配置。
- [x] **任务表迁移脚本**：已完成任务名称、描述、任务类型和旧物理导出关联字段的迁移脚本。
	> 直接新增非空 `task.task_name` 和可空 `task.description`；任务类型约束改为 `EXTRACT_FILL`/`EDIT_DOC`，不做存量行回填或类型转换；删除旧 `result_doc_id` 外键及列，保留 `result_editable_doc_id`。迁移文件：`sql/03_document_and_task_migration.sql`。目标数据库是否已执行仍见“待验证”。
- [x] **资产浏览与文件预览/下载**：新增部门文件分页列表、文件详情、解析内容预览和 MinIO 流式下载 API；全部以登录用户部门作为隔离条件。
	> 接口：`GET /api/v1/documents`、`GET /api/v1/documents/{documentId}`、`GET /api/v1/documents/{documentId}/preview`、`GET /api/v1/documents/{documentId}/download`。列表支持分类、文件名关键字和分页；详情返回版本历史与标签；预览按版本返回解析块及源位置；下载通过 `StreamingResponseBody` 返回并设置 `Content-Disposition`。跨部门或已删除文件按资源不存在处理。
- [x] **证据定位元数据**：解析块新增 `source_location`，记录 PDF 页码、DOCX 段落/表格行范围、Excel sheet 与行列范围和纯文本段落序号。
	> 迁移文件：`sql/04_document_block_source_location.sql`。解析器按文件类型生成统一 JSON 结构；预览接口原样返回，供前端证据点击定位。DOCX 使用 paragraphStart/paragraphEnd；表格使用 tableIndex/rowStart/rowEnd；Excel 使用 sheetName/rowStart/rowEnd/columnStart/columnEnd。
- [x] **任务管理与分配**：实现任务创建、列表/详情、文件版本范围关联、Schema/模板选择、处理员负载查询、手动/自动/跳过分配和状态机。
	> 新增 `TaskController`/`TaskService`。创建任务时校验文件版本、Schema、模板和处理员均属于当前部门；`EXTRACT_FILL` 必须选择 Schema，`EDIT_DOC` 不使用 Schema/模板。处理员只能查看和更新分配给自己的任务；分配员可查看部门处理员负载并手动或按最小负载自动分配。状态流转限制为 `PENDING→PROCESSING`、`PROCESSING→COMPLETED/FAILED`、`FAILED/NEEDS_RERUN→PROCESSING`，所有创建、分配和状态变更写入 `task_log`。

### 待验证

- [ ] **数据库迁移**：确认目标数据库已应用 `sql/02_document_dedup_and_manual_email_import.sql`、`sql/03_document_and_task_migration.sql`、`sql/04_document_block_source_location.sql` 和 `sql/05_extract_result_and_evidence.sql`；初始化脚本中的 `vector(1536)` 由迁移调整为 `vector(1024)`。迁移会清空旧向量，需安排已有文档重新解析/向量化。
- [ ] **DashScope 依赖与调用**：确认 `spring-ai-alibaba-starter-dashscope:2.0.3.0` 在实际 Maven 仓库可解析、Spring Boot 版本兼容、`ChatClient.Builder` 自动配置和 Chat 模型调用可用；验证 API Key 配置有效，且 `qwen3.7-text-embedding-flash` 实际返回 1024 维。
- [ ] **端到端验收**：在目标环境验证上传、MinIO 读取、解析、向量写入和状态更新；验证真实邮箱 UIDVALIDITY 变化和邮件附件失败重试。完整测试套件仍有 3 个存量失败（JWT 测试配置、IMAP 元数据断言、MyBatis-Plus lambda cache）；新增抽取相关 19 个测试已通过。
- [ ] **EXTRACT_FILL P1 端到端验收**：应用 `sql/05_extract_result_and_evidence.sql` 后，用真实 DashScope Key 验证 Schema 创建、任务异步执行、RAG 检索、P1 模型输出校验、结果查询和人工修改；确认数组字段、NOT_FOUND/AMBIGUOUS 状态和证据引用在真实数据上符合预期。
- [ ] **EDIT_DOC 端到端验收**：配置真实 DashScope Key 后验证 P2 检索规划、P3 首次生成、P4 diff 编辑、手动保存、版本回滚、P5/P6 RERUN 和显式完成任务；确认模型生成的补丁能通过严格应用器和 Tiptap/证据校验。
- [ ] **安全与一致性复核**：复核任务 `NEEDS_RERUN` 对历史结果有效性的统一判定、并发去重/版本追加，以及异步任务失败后的恢复与告警策略。

### 未完成

- [ ] **Schema 管理**：实现 Schema 的查询、创建、更新及部门隔离；支持选择已有 Schema。AI 对话生成和从模板解析生成 Schema 需在方案确认后实现。
- [x] **EXTRACT_FILL P1 字段抽取与结果管理**：按 Schema 字段/数组组生成检索查询，调用 RAG 与 LLM 完成字段级抽取、置信度和证据 block 写入、结果查看及人工修改（设置 `is_modified`）。检索只覆盖服务端授权的部门和任务文件版本。
	> 本轮实现范围（P1）：新增 Schema 最小 CRUD；按 `docs/内部格式规范.md` 与 `docs/prompt定义.md` 的 P1 协议实现确定性查询生成、RAG 检索、无状态 LLM 抽取、响应严格校验和结果落库；新增任务异步执行入口与结果查询/人工修改接口。`extract_result` 按规范迁移为 `schema_path + instance_path + value_json + status`，并新增 `extract_result_evidence` 支持多证据。模板回填、Excel 导出、EDIT_DOC 和 SSE 不在本轮。
- [x] **抽取结果 Excel 导出**：按请求生成“抽取结果 + 证据”两个 sheet 的 xlsx 并直接下载，不写入 MinIO 或文档资产库。
	> 接口：`GET /api/v1/tasks/{taskId}/extract-results/export`。新增 `ExtractExcelExportService`，包含字段值、状态、置信度、人工修改标记、证据块和 `sourceLocation`；对以 `= + - @` 开头的值做公式注入转义。已有单元测试。
- [ ] **模板回填**：Word/Excel 模板的占位符语法、数组明细行规则和模板格式范围尚未确定，待约定后实现。
- [ ] **活文档结果直接下载**：活文档 Word/PDF 均按请求生成并通过 HTTP 下载响应返回；不保存至 MinIO 或文档资产库。数据库保留结构化抽取结果和活文档版本 JSON。
- [ ] **执行进度与实时推送**：实现异步任务执行、进度状态以及 SSE 或轮询接口；补齐断线、重连、失败和超时处理。
- [x] **EDIT_DOC 后端核心闭环**：按 `docs/内部格式规范.md` 实现 Tiptap JSON 版本化文档、严格 unified diff、首次生成、AI 编辑、手动保存、版本历史、回滚、RERUN（P5+P6）、证据引用校验和显式完成任务。
	> 本轮实现首次生成（P2+P3）、AI 编辑（P2+P4）、手动保存、版本历史、回滚、RERUN（P5+P6）、显式完成任务；AI 调用采用同步接口，unified diff 使用自研严格应用器。新增 `EditableDocController`、`EditableDocService`、`EditableAiService`、`TiptapJsonValidator`、`CanonicalJsonSerializer`、`UnifiedDiffApplier` 和 `EditableEvidenceService`。
- [ ] **活文档导出与前端编辑器**：补齐 Word/PDF 导出、前端 Tiptap 编辑器、证据渲染和样式主题。
- [ ] **OpenAPI 文档**：当前尚未引入 Springdoc；添加与 Spring Boot 兼容的依赖，生成 Swagger UI/OpenAPI JSON，并决定文档接口采用认证还是开发环境公开。
- [ ] **测试与交付**：执行现有 Maven 定向测试和完整后端测试；补充任务状态机、部门越权、版本并发、RAG 过滤、活文档版本冲突及导出的测试；完成前后端闭环和性能/质量指标评估。

### 待讨论确定

- [ ] **文件预览方案**：当前采用解析块视图预览并依据 `source_location` 定位；是否引入 Office 转 PDF 的页级渲染服务仍待确定。
- [ ] **AI prompt设计、输出格式规范和代码校验**：确认抽取字段、置信度、证据块 ID 的输出格式；确认活文档 AI 编辑的 prompt 设计、输出 JSON 结构和校验规则。
- [ ] **自定义渲染样式**：只提供内置主题时不新增表；若用户需要创建、保存、共享和版本化自定义样式，再设计部门隔离的样式表，并决定活文档版本是否保存样式快照。
- [ ] **RAG 策略**：确认 chunk 粒度与表格文本化方式、Top-K、是否混合关键词检索/重排、查询按文档还是按字段生成，以及采用的聊天模型和成本/延迟限制。
- [ ] **遗留导出类别**：任务表的 `result_doc_id` 已由迁移移除；初始化脚本仍允许 `document.file_category=EXPORT`。确认是否保留该通用类别，或在后续迁移中移除；不要修改已运行的初始化脚本。
- [ ] **导出及验收标准**：确认 Word/PDF 模板和渲染样式范围、Excel 下载格式，以及准确率、耗时和真实邮箱验收指标。
