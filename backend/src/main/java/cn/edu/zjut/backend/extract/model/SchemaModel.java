package cn.edu.zjut.backend.extract.model;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Collections;
import java.util.Map;

/**
 * 校验并补全 additionalProperties 后的 Schema，以及按 schemaPath 索引的叶子字段。
 */
public record SchemaModel(
        ObjectNode normalizedSchema,
        String normalizedJson,
        Map<String, SchemaField> leaves) {

    public SchemaModel {
        leaves = Collections.unmodifiableMap(leaves);
    }

    public SchemaField findField(String schemaPath) {
        return leaves.get(schemaPath);
    }
}
