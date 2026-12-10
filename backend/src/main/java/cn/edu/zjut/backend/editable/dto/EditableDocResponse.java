package cn.edu.zjut.backend.editable.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;

public record EditableDocResponse(
        Long editableDocId,
        Long taskId,
        String title,
        String status,
        Long currentVersionId,
        Integer versionNo,
        String operationType,
        JsonNode content,
        LocalDateTime updatedAt) {
}
