package cn.edu.zjut.backend.task.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;

/**
 * 任务流转日志。
 */
public record TaskLogResponse(
        Long logId,
        Long operatorId,
        String operatorName,
        String action,
        JsonNode detail,
        LocalDateTime createdAt) {
}
