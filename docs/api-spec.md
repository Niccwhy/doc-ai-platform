# API 接口规范

## 一、 统一响应格式 (Result Wrapper)

无论后端内部怎么处理，**所有 HTTP 接口必须返回统一的 `Result` 结构**（文件下载和 SSE 除外）。前端 Axios 拦截器将依赖此结构。

```json
{
  "code": 200,          // 业务状态码（见下文），非 HTTP 状态码
  "message": "success", // 提示信息
  "data": { ... },      // 具体业务数据，可以是对象、数组或 null
  "traceId": "a1b2c3"   // 请求追踪 ID（可选，便于排查 Bug）
}
```

**业务状态码（code）规范**：
*   `200`：成功。
*   `400`：参数校验失败。
*   `401`：未登录或 Token 过期。
*   `403`：越权访问（如跨部门访问、处理员试图建任务）。
*   `404`：资源不存在。
*   `500`：系统内部异常（如数据库宕机、AI 接口超时）。

---

## 二、 URL 路径设计规范

1. **使用名词复数表示资源集合**，使用层级关系表示从属。
2. **统一前缀**：所有内部接口统一以 `/api/v1` 开头；外部 API 统一以 `/openapi/v1` 开头。
3. **动作解耦**：尽量用 HTTP 方法表达动作；实在无法用标准方法表达的复杂动作，使用 `POST /资源/动作`。

| 场景 | 正确示例 | 错误示例（严禁使用） |
| :--- | :--- | :--- |
| 获取任务列表 | `GET /api/v1/tasks` | `GET /api/v1/getTaskList` |
| 获取单条任务 | `GET /api/v1/tasks/{id}` | `GET /api/v1/task?id=1` |
| 创建任务 | `POST /api/v1/tasks` | `POST /api/v1/createTask` |
| 分配任务 (复杂动作) | `POST /api/v1/tasks/{id}/assign` | `POST /api/v1/assignTask` |
| 获取某任务的源文件 | `GET /api/v1/tasks/{id}/documents` | `GET /api/v1/documentListByTask` |

---

## 三、 HTTP 方法语义

*   `GET`：只读查询，**严禁**修改数据。
*   `POST`：创建新资源，或执行复杂动作。
*   `PUT`：全量更新资源（如修改活文档 JSON）。
*   `PATCH`：局部更新（如只修改任务状态）。
*   `DELETE`：删除资源（底层逻辑为软删除）。

---

## 四、 参数传递规范

1. **路径参数 (Path Variable)**：用于定位具体资源，如 `/tasks/{taskId}`。
2. **查询参数 (Query Parameter)**：用于分页、排序、过滤（GET 请求），如 `/documents?deptId=1&category=SOURCE`。
3. **请求体 (Request Body)**：用于 POST/PUT/PATCH，统一使用 **JSON** 格式（文件上传除外）。

---

## 五、 分页规范

由于系统中的文件池、任务池必然面临大数据量，必须统一分页参数和返回结构。

**请求参数**：
*   `pageNo`：当前页码，从 1 开始（默认 1）。
*   `pageSize`：每页条数（默认 10，最大 100）。

**返回结构（包含在 `data` 字段内）**：
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "total": 150,       // 总记录数
    "pageNo": 1,        // 当前页码
    "pageSize": 10,     // 每页大小
    "list": [ ... ]     // 当前页数据列表
  }
}
```

## 六、邮件发现与附件导入

邮件接口仅允许当前部门的 `ADMIN`、`DISPATCHER` 调用。查询接口只保存邮件正文文本和附件元信息，不读取附件二进制；附件只有在用户明确选择后才会从 IMAP 读取并写入 MinIO。

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| `POST` | `/api/v1/emails/discover` | 手动查询当前部门启用邮箱的新邮件，并保存元信息 |
| `GET` | `/api/v1/emails?status=UNPROCESSED` | 查询已发现邮件，可按处理状态筛选 |
| `GET` | `/api/v1/emails/{emailId}` | 查询邮件正文及附件元信息 |
| `POST` | `/api/v1/emails/{emailId}/attachments/import` | 按 `attachmentIds` 导入选中附件并创建文档版本 |
| `POST` | `/api/v1/emails/{emailId}/attachments/{attachmentId}/ignore` | 忽略单个附件 |
| `POST` | `/api/v1/emails/{emailId}/ignore` | 忽略邮件及尚未处理的附件 |

邮件状态为 `UNPROCESSED`、`PROCESSED`、`IGNORED`；附件状态还包括处理中、导入失败等内部状态。成功导入的附件通过 `document_version_id` 追溯对应版本。

## 七、文件版本追加

手动上传和邮件附件导入都由用户显式指定入库方式，系统不自动判断文件是哪个旧文件的更新版本。

手动上传参数：

```text
POST /api/v1/documents
file：文件
fileCategory：SOURCE 或 TEMPLATE，默认 SOURCE
uploadMode：NEW_DOCUMENT（默认）或 NEW_VERSION
targetDocumentId：uploadMode=NEW_VERSION 时必填
```

邮件附件导入请求体：

```json
{
  "attachmentIds": [1, 2],
  "uploadMode": "NEW_VERSION",
  "targetDocumentId": 100
}
```

版本追加规则：

- `NEW_DOCUMENT` 创建新的 `document` 和版本 1。
- `NEW_VERSION` 在 `targetDocumentId` 指定的文档下追加版本，版本号递增。
- 附加到旧版本的任务状态变为 `NEEDS_RERUN`；结构化抽取数据和活文档历史版本保留供追溯，并按任务状态判断是否有效。任务导出文件仅在请求时生成并直接下载，不作为持久化产物保存。
- 旧版本文件、解析块和历史任务记录保持不变。

版本查询：

```text
GET /api/v1/documents/{documentId}/versions
```

该接口返回每个版本的 `parseStatus`：`UPLOADED`、`PARSING`、`PARSED` 或 `FAILED`。新上传和新版本追加成功后自动提交后台解析；解析块和 1024 维 Embedding 向量按 `document_version_id` 保存。

## 八、部门标签库与文档打标

标签接口仅允许当前部门的 `ADMIN`、`DISPATCHER` 调用。部门 ID 从登录上下文读取，跨部门或已删除文档按资源不存在处理。标签名会去除首尾空格，同一部门内不可重名。

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/tags` | 查询当前部门标签库 |
| `POST` | `/api/v1/tags` | 创建标签，JSON：`{"tagName":"合同"}` |
| `PATCH` | `/api/v1/tags/{tagId}` | 重命名标签，JSON：`{"tagName":"采购合同"}` |
| `DELETE` | `/api/v1/tags/{tagId}` | 删除标签及其文档关联 |
| `GET` | `/api/v1/documents/{documentId}/tags` | 查询文档标签 |
| `POST` | `/api/v1/documents/{documentId}/tags/{tagId}` | 给文档添加标签 |
| `DELETE` | `/api/v1/documents/{documentId}/tags/{tagId}` | 从文档移除标签 |

文档标签关联的重复添加和移除均按幂等成功处理。标签名称不能为空且不超过 64 个字符；创建或重命名为部门内已存在名称时返回业务冲突码 `409`。

## 九、任务结果导出

EXTRACT_FILL 的抽取结果 Excel、模板回填文件，以及 EDIT_DOC 的 Word/PDF 导出，均由用户请求时生成并通过 HTTP 文件下载响应直接返回。导出文件不写入 MinIO、`document` 或 `document_version`；结构化抽取数据和活文档 JSON 版本仍保存在数据库中。下载接口需按任务所属部门和用户权限校验，响应设置正确的 `Content-Type` 和 `Content-Disposition`。具体下载路由随任务 API 一并定义。

## 十、部门资产浏览

资产浏览接口对所有已登录角色开放，部门 ID 从登录上下文读取。跨部门或已删除文件按资源不存在（`404`）处理。

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| `GET` | `/api/v1/documents?fileCategory=SOURCE&keyword=合同&pageNo=1&pageSize=10` | 分页查询当前部门文件，可按分类和文件名关键字筛选 |
| `GET` | `/api/v1/documents/{documentId}` | 查询文件详情，包含版本历史、当前版本和部门标签 |
| `GET` | `/api/v1/documents/{documentId}/preview?versionId=20` | 查询指定版本的解析块；不传 `versionId` 时使用当前版本 |
| `GET` | `/api/v1/documents/{documentId}/download?versionId=20` | 从 MinIO 流式下载指定版本文件；不传 `versionId` 时下载当前版本 |

`fileCategory` 支持 `SOURCE`、`TEMPLATE`、`EXPORT`；`pageNo` 默认 1，`pageSize` 默认 10，最大 100。列表返回统一分页结构。

预览返回示例：

```json
{
  "documentId": 10,
  "fileName": "合同.pdf",
  "versionId": 20,
  "versionNo": 1,
  "parseStatus": "PARSED",
  "blocks": [
    {
      "blockId": 100,
      "blockIndex": 3,
      "blockType": "PARAGRAPH",
      "content": "合同金额为人民币 100 万元。",
      "tableJson": null,
      "sourceLocation": {"type": "PDF", "pageNo": 2}
    }
  ]
}
```

解析块 `sourceLocation` 结构：

- PDF：`{"type":"PDF","pageNo":2}`
- DOCX 段落：`{"type":"DOCX","paragraphStart":12,"paragraphEnd":12}`
- DOCX 表格：`{"type":"DOCX","tableIndex":0,"rowStart":0,"rowEnd":24}`
- Excel：`{"type":"EXCEL","sheetName":"Sheet1","rowStart":0,"rowEnd":24,"columnStart":0,"columnEnd":5}`
- 纯文本：`{"type":"TEXT","paragraphStart":0,"paragraphEnd":0}`

下载接口成功时直接返回文件二进制流，不包裹 `Result`；失败时返回统一 `Result` 错误结构。

## 十一、任务管理与分配

任务管理接口按部门隔离。`ADMIN`、`DISPATCHER` 可创建、查看部门内全部任务并执行分配；`PROCESSOR` 只能查看和更新分配给自己的任务。任务状态只能通过状态接口变更，不允许直接写库。

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| `POST` | `/api/v1/tasks` | 创建任务，关联文件版本范围、Schema 和可选模板 |
| `GET` | `/api/v1/tasks?status=PENDING&taskType=EXTRACT_FILL&assigneeId=5&pageNo=1&pageSize=10` | 分页查询任务；处理员强制只返回自己的任务 |
| `GET` | `/api/v1/tasks/{taskId}` | 查询任务详情，包含文件范围、Schema、模板和流转日志 |
| `GET` | `/api/v1/tasks/{taskId}/documents` | 查询任务关联的文件版本范围 |
| `GET` | `/api/v1/tasks/workload` | 查询部门内处理员的活跃任务数和历史任务总数（仅 ADMIN/DISPATCHER） |
| `POST` | `/api/v1/tasks/{taskId}/assign` | 手动分配，JSON：`{"assigneeId":5}` |
| `POST` | `/api/v1/tasks/{taskId}/auto-assign` | 按活跃任务数最少自动分配处理员 |
| `POST` | `/api/v1/tasks/{taskId}/skip-assignment` | 跳过或清除分配，任务保持 `PENDING`/`NEEDS_RERUN` |
| `PATCH` | `/api/v1/tasks/{taskId}/status` | 状态流转，JSON：`{"status":"PROCESSING"}` |

创建任务请求示例：

```json
{
  "taskName": "二季度合同抽取",
  "description": "提取合同关键字段",
  "taskType": "EXTRACT_FILL",
  "schemaId": 8,
  "templateDocId": 12,
  "documents": [
    {"documentId": 10, "documentVersionId": 20},
    {"documentId": 11, "documentVersionId": 22}
  ],
  "assigneeId": null
}
```

约束：

- `EXTRACT_FILL` 必须选择 `schemaId`，`templateDocId` 可选且必须是当前部门的 `TEMPLATE` 文件。
- `EDIT_DOC` 不使用 `schemaId` 和 `templateDocId`。
- 同一任务中每个文件只能关联一个版本；文件和版本必须属于当前部门。
- 指定 `assigneeId` 时，该用户必须是当前部门启用状态的处理员。
- 任务状态流转：`PENDING → PROCESSING`、`PROCESSING → COMPLETED/FAILED`、`FAILED → PROCESSING`、`NEEDS_RERUN → PROCESSING`；未分配任务不能进入 `PROCESSING`。
- 创建、手动分配、自动分配、跳过分配和状态变更均写入 `task_log`。任务日志动作包括 `CREATE`、`ASSIGN`、`AUTO_ASSIGN`、`SKIP_ASSIGNMENT`、`STATUS_CHANGE`。

## 十二、Schema 管理

Schema 接口按部门隔离。`ADMIN`、`DISPATCHER` 可创建、更新和删除；本部门已登录用户可查询。`schema_json` 必须符合 `docs/内部格式规范.md`，根节点为 `object`，字段 key 使用小写 snake_case，暂不支持 `$ref`、`oneOf`、`anyOf` 等关键字。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/v1/schemas` | 查询本部门 Schema 列表 |
| `GET` | `/api/v1/schemas/{schemaId}` | 查询 Schema 详情 |
| `POST` | `/api/v1/schemas` | 创建 Schema |
| `PUT` | `/api/v1/schemas/{schemaId}` | 更新 Schema；已被任务引用时返回 `409` |
| `DELETE` | `/api/v1/schemas/{schemaId}` | 删除 Schema；已被任务引用时返回 `409` |

创建/更新请求示例：

```json
{
  "name": "采购合同抽取",
  "promptText": "金额只取合同正文中明确标注的总价",
  "schemaJson": {
    "type": "object",
    "title": "采购合同信息",
    "properties": {
      "contract_no": {
        "type": "string",
        "title": "合同编号",
        "description": "合同正文中明确标注的合同编号"
      }
    }
  }
}
```

同一部门内 Schema 名称唯一，重复时返回 `409`。

## 十三、EXTRACT_FILL 执行与结果

只有 `EXTRACT_FILL` 任务可以执行；任务必须关联 Schema，且所有源文件版本都已解析完成（`parse_status = PARSED`）。执行入口为异步：接口先原子领取任务并置为 `PROCESSING`，后台完成查询生成、RAG 检索、P1 模型抽取、响应校验和结果落库。任务状态通过 `GET /api/v1/tasks/{taskId}` 轮询。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/tasks/{taskId}/execute` | 触发 EXTRACT_FILL 抽取，返回 `PROCESSING` |
| `GET` | `/api/v1/tasks/{taskId}/extract-results` | 查询抽取结果及证据 |
| `GET` | `/api/v1/tasks/{taskId}/extract-results/export` | 生成并下载抽取结果 Excel |
| `PATCH` | `/api/v1/tasks/{taskId}/extract-results/{resultId}` | 人工修改结果值，设置 `is_modified = 1` |

Excel 导出会生成两个 sheet：

- `抽取结果`：结果 ID、字段路径、实例路径、字段值、状态、置信度、人工修改、文档 ID、证据块 ID
- `证据`：结果 ID、字段路径、实例路径、块 ID、文档 ID、版本 ID、文件名、块序号、块类型、内容、源位置

导出文件按请求生成并通过 `Content-Disposition` 下载，不写入 MinIO、`document` 或 `document_version`。以 `= + - @` 开头的字段值会做公式注入转义。

执行权限：`ADMIN`、`DISPATCHER` 或当前任务处理员；`PROCESSOR` 只能执行和查看分配给自己的任务。

结果查询返回示例：

```json
{
  "resultId": 100,
  "schemaPath": "/basic_info/contract_no",
  "instancePath": "",
  "value": "PO-2026-001",
  "status": "FOUND",
  "confidence": 0.98,
  "isModified": 0,
  "documentId": 10,
  "evidence": [
    {
      "blockId": 17,
      "documentId": 10,
      "documentVersionId": 20,
      "fileName": "合同.pdf",
      "blockIndex": 3,
      "blockType": "PARAGRAPH",
      "content": "合同编号：PO-2026-001",
      "sourceLocation": {"type": "PDF", "pageNo": 2}
    }
  ]
}
```

人工修改请求体：

```json
{"value": "PO-2026-002"}
```

- `value` 必须符合该字段在 Schema 中的类型和枚举约束；传 `null` 时结果状态改为 `NOT_FOUND`。
- 只有 `COMPLETED` 或 `FAILED` 状态的任务允许人工修改；`PROCESSING` 时返回 `409`。
- 重新执行时保留 `is_modified = 1` 的人工修改，不覆盖用户已确认的值。
- 证据块 ID 必须来自本次对应字段的 RAG 检索结果；服务端会校验后再落库。

## 十四、EDIT_DOC 活文档

EDIT_DOC 任务通过以下接口生成、编辑和版本化活文档。所有接口按任务所属部门隔离，`ADMIN`、`DISPATCHER` 或当前任务处理员可调用；`PROCESSOR` 只能操作分配给自己的任务。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/tasks/{taskId}/editable-doc/generate` | 首次生成活文档，返回版本 1 |
| `GET` | `/api/v1/tasks/{taskId}/editable-doc` | 查询当前活文档和最新版本 |
| `GET` | `/api/v1/tasks/{taskId}/editable-doc/versions` | 查询全部版本 |
| `POST` | `/api/v1/tasks/{taskId}/editable-doc/edit` | 自然语言 AI 编辑，追加版本 |
| `PUT` | `/api/v1/tasks/{taskId}/editable-doc` | 手动保存，追加版本 |
| `POST` | `/api/v1/tasks/{taskId}/editable-doc/rollback` | 回滚到指定版本 |
| `POST` | `/api/v1/tasks/{taskId}/editable-doc/rerun` | 刷新过时证据并追加版本 |
| `POST` | `/api/v1/tasks/{taskId}/editable-doc/complete` | 标记任务完成 |

首次生成请求：

```json
{
  "title": "采购合同摘要",
  "command": "根据源文件生成一份采购合同摘要，保留合同编号、签订日期和采购明细"
}
```

AI 编辑请求：

```json
{
  "baseVersionId": 200,
  "command": "把合同编号加粗，并补充付款期限"
}
```

手动保存请求：

```json
{
  "baseVersionId": 200,
  "content": {
    "type": "doc",
    "content": [
      {
        "type": "paragraph",
        "attrs": {"id": "d284f696-2489-4c8f-b477-38f09c630d04"},
        "content": [{"type": "text", "text": "合同编号：PO-2026-001"}]
      }
    ]
  }
}
```

回滚请求：

```json
{"targetVersionId": 200}
```

RERUN 请求：

```json
{"baseVersionId": 200}
```

约束：

- `content` 使用 Tiptap/ProseMirror JSON；服务端包装为 `{"schemaVersion":1,"editor":"tiptap","content":...}` 后保存。
- 所有保存都追加新版本，不原地修改历史版本；`baseVersionId` 与当前版本不一致时返回 `409`。
- 回滚删除目标版本之后的所有版本；RERUN 成功追加新版本，不删除历史。
- `evidence` Mark 只能引用该任务授权文件版本中的解析块，服务端会校验 `documentId`、`documentVersionId`、`blockId` 三元组。
- 节点 ID 由服务端补全或校正；重复/非法 ID 会被替换，不允许客户端伪造。
- 首次生成时任务进入 `PROCESSING`；用户显式调用 `complete` 后任务变为 `COMPLETED`、活文档变为 `FINAL`。
- 源文件版本追加后任务变为 `NEEDS_RERUN`；调用 `rerun` 成功后任务回到 `PROCESSING`，仍可继续编辑或再次完成。
- Word/PDF 导出不在本接口范围内。