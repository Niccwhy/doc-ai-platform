package cn.edu.zjut.backend.task.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 创建任务请求。EXTRACT_FILL 必须指定 Schema，EDIT_DOC 不使用 Schema 和模板。
 */
public record CreateTaskRequest(
        @NotBlank(message = "任务名称不能为空")
        @Size(max = 255, message = "任务名称不能超过 255 个字符")
        String taskName,

        @Size(max = 2000, message = "任务描述不能超过 2000 个字符")
        String description,

        @NotBlank(message = "任务类型不能为空")
        String taskType,

        Long schemaId,

        Long templateDocId,

        @NotEmpty(message = "任务必须至少关联一个文件版本")
        @Valid
        List<TaskDocumentRequest> documents,

        Long assigneeId) {
}
