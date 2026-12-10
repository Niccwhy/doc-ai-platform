package cn.edu.zjut.backend.extract.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.List;

public record ValidatedResult(
        String schemaPath,
        String instancePath,
        JsonNode value,
        String status,
        BigDecimal confidence,
        List<Long> evidenceBlockIds,
        Long documentId) {
}
