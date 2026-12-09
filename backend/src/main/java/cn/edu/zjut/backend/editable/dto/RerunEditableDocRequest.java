package cn.edu.zjut.backend.editable.dto;

import jakarta.validation.constraints.NotNull;

public record RerunEditableDocRequest(
        @NotNull(message = "baseVersionId 不能为空") Long baseVersionId) {
}
