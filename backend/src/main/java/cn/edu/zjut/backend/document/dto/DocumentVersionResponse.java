package cn.edu.zjut.backend.document.dto;

import java.time.LocalDateTime;

public record DocumentVersionResponse(
        Long id,
        Long documentId,
        Integer versionNo,
        Long fileSize,
        String sha256,
        String parseStatus,
        Integer isCurrent,
        LocalDateTime createdAt) {
}
