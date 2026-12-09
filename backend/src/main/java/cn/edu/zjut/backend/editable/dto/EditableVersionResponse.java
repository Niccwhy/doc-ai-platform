package cn.edu.zjut.backend.editable.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;

public record EditableVersionResponse(
        Long versionId,
        Integer versionNo,
        String operationType,
        Long createdBy,
        LocalDateTime createdAt,
        JsonNode content) {
}
