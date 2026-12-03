package cn.edu.zjut.backend.document.dto;

import java.util.List;

/**
 * 指定文件版本的解析内容预览。
 */
public record DocumentPreviewResponse(
        Long documentId,
        String fileName,
        Long versionId,
        Integer versionNo,
        String parseStatus,
        List<DocumentBlockResponse> blocks) {
}
