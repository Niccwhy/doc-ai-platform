package cn.edu.zjut.backend.editable.dto;

import jakarta.validation.constraints.NotNull;

public record RollbackEditableDocRequest(
        @NotNull(message = "targetVersionId 不能为空") Long targetVersionId) {
}
