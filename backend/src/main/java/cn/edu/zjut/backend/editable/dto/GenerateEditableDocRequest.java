package cn.edu.zjut.backend.editable.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GenerateEditableDocRequest(
        @Size(max = 255, message = "标题不能超过 255 个字符") String title,
        @NotBlank(message = "生成指令不能为空") String command) {
}
