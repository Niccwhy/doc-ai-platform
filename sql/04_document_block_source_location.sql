-- 为解析块增加源位置元数据，用于证据点击定位源文件。
-- source_location 示例：
--   {"type":"PDF","pageNo":3}
--   {"type":"DOCX","paragraphStart":12,"paragraphEnd":12}
--   {"type":"DOCX","tableIndex":0,"rowStart":0,"rowEnd":24}
--   {"type":"EXCEL","sheetName":"Sheet1","rowStart":0,"rowEnd":24,"columnStart":0,"columnEnd":5}
--   {"type":"TEXT","paragraphStart":0,"paragraphEnd":0}

ALTER TABLE document_block
    ADD COLUMN IF NOT EXISTS source_location JSONB;

COMMENT ON COLUMN document_block.source_location IS '解析块在源文件中的位置元数据（PDF 页码、DOCX 段落/表格行、Excel sheet 与行列等）';
