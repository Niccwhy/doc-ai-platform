package cn.edu.zjut.backend.task.dto;

/**
 * 任务关联的文件版本范围。
 */
public record TaskDocumentResponse(
        Long documentId,
        String fileName,
        String fileCategory,
        Long documentVersionId,
        Integer versionNo,
        String parseStatus) {
}
