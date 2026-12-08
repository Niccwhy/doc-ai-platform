package cn.edu.zjut.backend.rag.dto;

import lombok.Data;

@Data
public class RetrievedEvidence {

    private Long blockId;
    private Long documentId;
    private Long documentVersionId;
    private String fileName;
    private Integer blockIndex;
    private String blockType;
    private String content;
    private String sourceLocationJson;
    private Double similarity;
}