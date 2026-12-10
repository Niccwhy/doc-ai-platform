package cn.edu.zjut.backend.extract.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * Schema 中一个可抽取叶子字段的运行时描述。
 */
public record SchemaField(
        String schemaPath,
        List<String> types,
        boolean nullable,
        List<JsonNode> enumValues,
        String title,
        String description,
        List<String> titleTrail,
        List<String> instancePattern) {
}
