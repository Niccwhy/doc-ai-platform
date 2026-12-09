package cn.edu.zjut.backend.extract.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.List;

public record ExtractResultResponse(
        Long resultId,
        String schemaPath,
        String instancePath,
        JsonNode value,
        String status,
        BigDecimal confidence,
        Integer isModified,
        Long documentId,
        List<ExtractEvidenceResponse> evidence) {
}
