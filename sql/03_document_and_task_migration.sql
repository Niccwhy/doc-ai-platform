-- 文档版本状态、Embedding 维度及任务表结构迁移。

ALTER TABLE task DROP CONSTRAINT IF EXISTS chk_task_type;
ALTER TABLE task ADD CONSTRAINT chk_task_type
    CHECK (task_type IN ('EXTRACT_FILL', 'EDIT_DOC'));

ALTER TABLE task ADD COLUMN task_name VARCHAR(255) NOT NULL;
ALTER TABLE task ADD COLUMN description TEXT;

ALTER TABLE task DROP CONSTRAINT IF EXISTS fk_task_res_doc;
ALTER TABLE task DROP COLUMN IF EXISTS result_doc_id;

ALTER TABLE task DROP CONSTRAINT IF EXISTS chk_task_status;
ALTER TABLE task ADD CONSTRAINT chk_task_status
    CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'NEEDS_RERUN'));

DROP INDEX IF EXISTS idx_block_embedding;
ALTER TABLE document_block
    ALTER COLUMN embedding TYPE vector(1024)
    USING NULL::vector(1024);
CREATE INDEX idx_block_embedding
    ON document_block USING hnsw (embedding vector_cosine_ops);
