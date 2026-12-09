package cn.edu.zjut.backend.extract.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;

public record UpdateExtractResultRequest(@NotNull(message = "value 不能省略") JsonNode value) {
}
