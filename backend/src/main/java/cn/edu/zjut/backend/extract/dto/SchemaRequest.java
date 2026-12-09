package cn.edu.zjut.backend.extract.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SchemaRequest(
        @NotBlank(message = "Schema 名称不能为空")
        @Size(max = 128, message = "Schema 名称不能超过 128 个字符")
        String name,

        @Size(max = 4000, message = "抽取说明不能超过 4000 个字符")
        String promptText,

        @NotNull(message = "schemaJson 不能为空")
        JsonNode schemaJson) {
}
