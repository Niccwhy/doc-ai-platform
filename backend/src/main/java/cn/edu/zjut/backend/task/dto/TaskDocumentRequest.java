package cn.edu.zjut.backend.task.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 任务关联的文件版本范围。
 */
public record TaskDocumentRequest(
        @NotNull(message = "documentId 不能为空")
        Long documentId,

        @NotNull(message = "documentVersionId 不能为空")
        Long documentVersionId) {
}
