-- 抽取结果按 docs/内部格式规范.md 的 P1 协议改造。
-- 迁移前 extract_result 仅有平铺字段和单个证据，无法表达 instancePath、原生 JSON 值和多证据。

-- 1. 保留旧字段数据，重命名并转换类型。
ALTER TABLE extract_result RENAME COLUMN field_key TO schema_path;
ALTER TABLE extract_result ALTER COLUMN schema_path TYPE VARCHAR(512);

ALTER TABLE extract_result RENAME COLUMN field_value TO value_json;
ALTER TABLE extract_result ALTER COLUMN value_json TYPE JSONB USING to_jsonb(value_json);

-- 2. 新增路径实例与状态字段。
ALTER TABLE extract_result ADD COLUMN instance_path VARCHAR(512) NOT NULL DEFAULT '';
ALTER TABLE extract_result ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'FOUND';

ALTER TABLE extract_result DROP CONSTRAINT IF EXISTS chk_extract_result_status;
ALTER TABLE extract_result ADD CONSTRAINT chk_extract_result_status
    CHECK (status IN ('FOUND', 'NOT_FOUND', 'AMBIGUOUS'));

-- NOT_FOUND 结果没有来源文档。
ALTER TABLE extract_result ALTER COLUMN document_id DROP NOT NULL;

-- 3. 一个字段结果可以关联多个证据块。
CREATE TABLE IF NOT EXISTS extract_result_evidence (
    id BIGSERIAL PRIMARY KEY,
    result_id BIGINT NOT NULL,
    evidence_block_id BIGINT NOT NULL,
    ordinal INT NOT NULL DEFAULT 0,
    CONSTRAINT fk_ere_result FOREIGN KEY (result_id)
        REFERENCES extract_result(id) ON DELETE CASCADE,
    CONSTRAINT fk_ere_block FOREIGN KEY (evidence_block_id)
        REFERENCES document_block(id) ON DELETE CASCADE,
    CONSTRAINT uk_ere_result_block UNIQUE (result_id, evidence_block_id)
);
CREATE INDEX IF NOT EXISTS idx_ere_result ON extract_result_evidence(result_id);

-- 旧单证据先迁入新表，再删除旧列。
INSERT INTO extract_result_evidence (result_id, evidence_block_id, ordinal)
SELECT id, evidence_block_id, 0
FROM extract_result
WHERE evidence_block_id IS NOT NULL
ON CONFLICT (result_id, evidence_block_id) DO NOTHING;

ALTER TABLE extract_result DROP CONSTRAINT IF EXISTS fk_res_block;
ALTER TABLE extract_result DROP COLUMN IF EXISTS evidence_block_id;

-- 4. 同一任务的同一字段路径只保留一条结果，避免重复执行产生重复数据。
CREATE UNIQUE INDEX IF NOT EXISTS uk_extract_result_task_path
    ON extract_result (task_id, schema_path, instance_path);

-- 5. 部门内 Schema 名称唯一。
CREATE UNIQUE INDEX IF NOT EXISTS uk_extract_schema_dept_name
    ON extract_schema (dept_id, name);
