package cn.edu.zjut.backend.document.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 解析块预览，sourceLocation 用于在源文件中定位证据。
 */
public record DocumentBlockResponse(
        Long blockId,
        Integer blockIndex,
        String blockType,
        String content,
        JsonNode tableJson,
        JsonNode sourceLocation) {
}
