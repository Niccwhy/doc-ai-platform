package cn.edu.zjut.backend.task.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 手动分配任务请求。
 */
public record AssignTaskRequest(
        @NotNull(message = "assigneeId 不能为空")
        Long assigneeId) {
}
