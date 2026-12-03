package cn.edu.zjut.backend.task.dto;

/**
 * 处理员任务负载。
 */
public record WorkloadResponse(
        Long userId,
        String username,
        String realName,
        long activeTaskCount,
        long totalTaskCount) {
}
