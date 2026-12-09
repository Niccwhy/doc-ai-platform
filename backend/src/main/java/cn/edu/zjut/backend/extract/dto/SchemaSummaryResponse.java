package cn.edu.zjut.backend.extract.dto;

import java.time.LocalDateTime;

public record SchemaSummaryResponse(
        Long id,
        String name,
        String promptText,
        LocalDateTime createdAt) {
}
