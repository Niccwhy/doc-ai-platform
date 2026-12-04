package cn.edu.zjut.backend.document.dto;

import java.time.LocalDateTime;

public record TagResponse(Long id, String tagName, LocalDateTime createdAt) {
}
