package cn.edu.zjut.backend.extract.dto;

import lombok.Data;

/**
 * 结果证据块的查询投影，供结果接口直接返回前端。
 */
@Data
public class ExtractEvidenceRow {

    private Long resultId;
    private Long blockId;
    private Long documentId;
    private Long documentVersionId;
    private String fileName;
    private Integer blockIndex;
    private String blockType;
    private String content;
    private String sourceLocationJson;
}
