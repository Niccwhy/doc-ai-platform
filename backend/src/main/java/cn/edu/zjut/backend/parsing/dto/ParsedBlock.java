package cn.edu.zjut.backend.parsing.dto;

/**
 * 解析块；sourceLocation 为源位置元数据 JSON，未提供时为 null。
 */
public record ParsedBlock(String blockType, String content, String tableJson, String sourceLocation) {
}
