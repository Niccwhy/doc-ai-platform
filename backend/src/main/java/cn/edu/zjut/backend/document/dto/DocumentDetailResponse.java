package cn.edu.zjut.backend.document.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 部门文件详情，包含版本历史与部门标签。
 */
public record DocumentDetailResponse(
        Long documentId,
        String fileName,
        String fileCategory,
        String sourceType,
        Long uploaderId,
        String uploaderName,
        LocalDateTime createdAt,
        DocumentVersionResponse currentVersion,
        List<DocumentVersionResponse> versions,
        List<TagResponse> tags) {
}
