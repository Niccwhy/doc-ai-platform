package cn.edu.zjut.backend.task.dto;

import java.time.LocalDateTime;

/**
 * 任务列表项。
 */
public record TaskSummaryResponse(
        Long taskId,
        String taskName,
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
        int documentCount,
        LocalDateTime createdAt,
        LocalDateTime completedAt) {
}
