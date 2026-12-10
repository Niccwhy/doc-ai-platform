package cn.edu.zjut.backend.extract.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;

public record SchemaDetailResponse(
        Long id,
        String name,
        String promptText,
        JsonNode schemaJson,
        Long creatorId,
        LocalDateTime createdAt) {
}
