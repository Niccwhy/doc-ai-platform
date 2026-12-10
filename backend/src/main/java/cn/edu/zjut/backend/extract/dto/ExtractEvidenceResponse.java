package cn.edu.zjut.backend.extract.dto;

import com.fasterxml.jackson.databind.JsonNode;

public record ExtractEvidenceResponse(
        Long blockId,
        Long documentId,
        Long documentVersionId,
        String fileName,
        Integer blockIndex,
        String blockType,
        String content,
        JsonNode sourceLocation) {
}
