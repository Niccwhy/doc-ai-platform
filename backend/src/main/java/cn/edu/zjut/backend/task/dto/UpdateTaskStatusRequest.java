package cn.edu.zjut.backend.task.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 任务状态流转请求。
 */
public record UpdateTaskStatusRequest(
        @NotBlank(message = "status 不能为空")
        String status) {
}
