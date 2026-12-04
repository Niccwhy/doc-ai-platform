package cn.edu.zjut.backend.document.dto;

import java.time.LocalDateTime;

/**
 * 部门文件列表项，包含当前版本的解析状态。
 */
public record DocumentListItemResponse(
        Long documentId,
        String fileName,
        String fileCategory,
        String sourceType,
        Long uploaderId,
        String uploaderName,
        Long currentVersionId,
        Integer versionNo,
        Long fileSize,
        String parseStatus,
        LocalDateTime createdAt) {
}
