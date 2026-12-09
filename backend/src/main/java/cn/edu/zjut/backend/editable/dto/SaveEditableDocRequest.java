package cn.edu.zjut.backend.editable.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;

public record SaveEditableDocRequest(
        @NotNull(message = "baseVersionId 不能为空") Long baseVersionId,
        @NotNull(message = "content 不能为空") JsonNode content) {
}
