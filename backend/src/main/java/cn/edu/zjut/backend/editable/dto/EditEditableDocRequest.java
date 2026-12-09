package cn.edu.zjut.backend.editable.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record EditEditableDocRequest(
        @NotNull(message = "baseVersionId 不能为空") Long baseVersionId,
        @NotBlank(message = "编辑指令不能为空") String command) {
}
