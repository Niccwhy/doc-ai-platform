package cn.edu.zjut.backend.task.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务详情，包含文件版本范围、Schema、模板和流转日志。
 */
public record TaskDetailResponse(
        Long taskId,
        String taskName,
        String description,
        String taskType,
        String status,
        Long creatorId,
        String creatorName,
        Long assigneeId,
        String assigneeName,
        Long schemaId,
        String schemaName,
        Long templateDocId,
        String templateFileName,
        List<TaskDocumentResponse> documents,
        List<TaskLogResponse> logs,
        LocalDateTime createdAt,
        LocalDateTime completedAt) {
}
