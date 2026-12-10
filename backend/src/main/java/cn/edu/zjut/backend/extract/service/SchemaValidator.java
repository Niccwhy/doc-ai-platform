package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.model.SchemaField;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 校验 docs/内部格式规范.md 定义的 Schema，并构建抽取所需的叶子字段模型。
 */
@Component
@RequiredArgsConstructor
public class SchemaValidator {

    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final Pattern ARRAY_INDEX_PATTERN = Pattern.compile("0|[1-9][0-9]*");
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "object", "array", "string", "number", "integer", "boolean", "null");
    private static final Set<String> ALLOWED_KEYWORDS = Set.of(
            "$schema", "type", "title", "description", "properties", "required",
            "additionalProperties", "items", "enum", "default");
    private static final int MAX_SCHEMA_BYTES = 1024 * 1024;
    private static final int MAX_DEPTH = 20;
    private static final int MAX_TITLE_LENGTH = 255;
    private static final int MAX_DESCRIPTION_LENGTH = 2000;

    private final ObjectMapper objectMapper;

    public SchemaModel validateAndNormalize(JsonNode schemaJson) {
        if (schemaJson == null || !schemaJson.isObject()) {
            throw new BizException(400, "Schema 根节点必须是 object");
        }
        try {
            if (objectMapper.writeValueAsBytes(schemaJson).length > MAX_SCHEMA_BYTES) {
                throw new BizException(400, "Schema 不能超过 1 MB");
            }
        } catch (JsonProcessingException exception) {
            throw new BizException(400, "Schema 序列化失败", exception);
        }

        ObjectNode root = (ObjectNode) schemaJson.deepCopy();
        JsonNode rootType = root.get("type");
        if (rootType == null || !rootType.isTextual() || !"object".equals(rootType.asText())) {
            throw new BizException(400, "Schema 根节点 type 必须是 object");
        }
        List<SchemaField> fields = new ArrayList<>();
        walkNode(root, "", List.of(), List.of(), null, 0, fields);
        if (fields.isEmpty()) {
            throw new BizException(400, "Schema 至少需要一个可抽取的叶子字段");
        }

        Map<String, SchemaField> leaves = new LinkedHashMap<>();
        for (SchemaField field : fields) {
            if (leaves.putIfAbsent(field.schemaPath(), field) != null) {
                throw new BizException(400, "Schema 存在重复字段路径: " + field.schemaPath());
            }
        }

        String normalizedJson;
        try {
            normalizedJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (JsonProcessingException exception) {
            throw new BizException(400, "Schema 序列化失败", exception);
        }
        return new SchemaModel(root, normalizedJson, leaves);
    }

    /**
     * 校验人工修改或模型返回值是否符合字段类型与枚举约束。
     */
    public void validateValue(SchemaField field, JsonNode value) {
        if (value == null || value.isNull()) {
            if (!field.nullable()) {
                throw new BizException(400, "字段不允许为空: " + field.schemaPath());
            }
            return;
        }
        boolean typeMatched = field.types().stream().anyMatch(type -> matchesType(value, type));
        if (!typeMatched) {
            throw new BizException(400, "字段值类型不符合 Schema: " + field.schemaPath());
        }
        if (!field.enumValues().isEmpty()
                && field.enumValues().stream().noneMatch(candidate -> candidate.equals(value))) {
            throw new BizException(400, "字段值不在枚举范围内: " + field.schemaPath());
        }
    }

    /**
     * 校验实例路径是否落在该字段所属的数组实例上；非数组字段必须是空路径。
     */
    public void validateInstancePath(SchemaField field, String instancePath) {
        List<String> pattern = field.instancePattern();
        if (pattern.isEmpty()) {
            if (instancePath != null && !instancePath.isEmpty()) {
                throw new BizException(502, "非数组字段的 instancePath 必须为空: " + field.schemaPath());
            }
            return;
        }
        if (instancePath == null || !instancePath.startsWith("/")) {
            throw new BizException(502, "instancePath 格式非法: " + field.schemaPath());
        }
        String[] actualTokens = instancePath.substring(1).split("/", -1);
        if (actualTokens.length != pattern.size()) {
            throw new BizException(502, "instancePath 与字段路径不匹配: " + field.schemaPath());
        }
        for (int index = 0; index < pattern.size(); index++) {
            String expected = pattern.get(index);
            String actual = unescapePointerToken(actualTokens[index]);
            if ("*".equals(expected)) {
                if (!ARRAY_INDEX_PATTERN.matcher(actual).matches()) {
                    throw new BizException(502, "instancePath 数组下标非法: " + instancePath);
                }
            } else if (!expected.equals(actual)) {
                throw new BizException(502, "instancePath 与字段路径不匹配: " + field.schemaPath());
            }
        }
    }

    private void walkNode(ObjectNode node, String schemaPath, List<String> instancePattern,
                          List<String> titleTrail, String fallbackKey, int depth,
                          List<SchemaField> fields) {
        if (depth > MAX_DEPTH) {
            throw new BizException(400, "Schema 嵌套层级不能超过 " + MAX_DEPTH);
        }
        validateKeywords(node);
        validateAnnotations(node);

        List<String> declaredTypes = readTypes(node);
        boolean nullable = declaredTypes.contains("null");
        List<String> types = declaredTypes.stream().filter(type -> !"null".equals(type)).toList();
        if (types.isEmpty()) {
            throw new BizException(400, "Schema 字段缺少有效 type");
        }
        if (types.size() > 1) {
            throw new BizException(400, "暂不支持多个非空类型的联合 Schema");
        }
        String structuralType = types.getFirst();
        if (nullable && ("object".equals(structuralType) || "array".equals(structuralType))) {
            throw new BizException(400, "object/array 暂不支持与 null 的联合类型");
        }

        List<JsonNode> enumValues = readEnum(node, types, nullable);
        String ownTitle = textOrDefault(node, "title", fallbackKey);
        String description = textOrNull(node, "description");
        List<String> currentTrail = appendTrail(titleTrail, ownTitle);

        switch (structuralType) {
            case "object" -> validateObject(node, schemaPath, instancePattern, currentTrail, depth, fields);
            case "array" -> validateArray(node, schemaPath, instancePattern, currentTrail, fallbackKey, depth, fields);
            default -> fields.add(new SchemaField(
                    schemaPath,
                    List.copyOf(types),
                    nullable,
                    List.copyOf(enumValues),
                    ownTitle == null ? lastPathToken(schemaPath) : ownTitle,
                    description,
                    List.copyOf(ownTitle == null ? titleTrail : currentTrail),
                    List.copyOf(instancePattern)));
        }
    }

    private void validateObject(ObjectNode node, String schemaPath, List<String> instancePattern,
                                List<String> titleTrail, int depth, List<SchemaField> fields) {
        JsonNode propertiesNode = node.get("properties");
        if (propertiesNode == null || !propertiesNode.isObject() || propertiesNode.isEmpty()) {
            throw new BizException(400, "object 字段必须包含非空 properties: " + displayPath(schemaPath));
        }
        JsonNode additionalProperties = node.get("additionalProperties");
        if (additionalProperties != null && !additionalProperties.isBoolean()) {
            throw new BizException(400, "additionalProperties 必须是布尔值");
        }
        if (additionalProperties != null && additionalProperties.asBoolean(true)) {
            throw new BizException(400, "additionalProperties 必须为 false");
        }
        node.put("additionalProperties", false);
        validateRequired(node, propertiesNode);

        propertiesNode.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            if (!KEY_PATTERN.matcher(key).matches()) {
                throw new BizException(400, "Schema 字段 key 必须是小写 snake_case: " + key);
            }
            if (!entry.getValue().isObject()) {
                throw new BizException(400, "Schema 字段定义必须是 object: " + key);
            }
            walkNode((ObjectNode) entry.getValue(),
                    schemaPath + "/" + escapePointerToken(key),
                    instancePattern,
                    titleTrail,
                    key,
                    depth + 1,
                    fields);
        });
    }

    private void validateArray(ObjectNode node, String schemaPath, List<String> instancePattern,
                               List<String> titleTrail, String fallbackKey, int depth,
                               List<SchemaField> fields) {
        JsonNode itemsNode = node.get("items");
        if (itemsNode == null || !itemsNode.isObject()) {
            throw new BizException(400, "array 字段必须包含 object 类型的 items: " + displayPath(schemaPath));
        }
        List<String> itemPattern = appendArrayPattern(instancePattern, fallbackKey);
        String itemPath = schemaPath + "/*";

        List<String> declaredTypes = readTypes((ObjectNode) itemsNode);
        boolean nullable = declaredTypes.contains("null");
        List<String> types = declaredTypes.stream().filter(type -> !"null".equals(type)).toList();
        if (types.isEmpty()) {
            throw new BizException(400, "数组 items 缺少有效 type");
        }
        if (types.size() > 1) {
            throw new BizException(400, "暂不支持多个非空类型的联合 Schema");
        }
        String structuralType = types.getFirst();
        if ("object".equals(structuralType) || "array".equals(structuralType)) {
            walkNode((ObjectNode) itemsNode, itemPath, itemPattern, titleTrail, null, depth + 1, fields);
            return;
        }

        validateKeywords((ObjectNode) itemsNode);
        validateAnnotations((ObjectNode) itemsNode);
        List<JsonNode> enumValues = readEnum((ObjectNode) itemsNode, types, nullable);
        String itemTitle = textOrDefault((ObjectNode) itemsNode, "title", null);
        String itemDescription = textOrNull((ObjectNode) itemsNode, "description");
        String leafTitle = itemTitle != null ? itemTitle : (fallbackKey == null ? "item" : fallbackKey);
        List<String> leafTrail = itemTitle == null ? titleTrail : appendTrail(titleTrail, itemTitle);
        fields.add(new SchemaField(
                itemPath,
                List.copyOf(types),
                nullable,
                List.copyOf(enumValues),
                leafTitle,
                itemDescription,
                List.copyOf(leafTrail),
                List.copyOf(itemPattern)));
    }

    private List<String> readTypes(ObjectNode node) {
        JsonNode typeNode = node.get("type");
        if (typeNode == null) {
            throw new BizException(400, "Schema 字段缺少 type");
        }
        List<String> types = new ArrayList<>();
        if (typeNode.isTextual()) {
            types.add(typeNode.asText());
        } else if (typeNode.isArray() && !typeNode.isEmpty()) {
            for (JsonNode item : typeNode) {
                if (!item.isTextual()) {
                    throw new BizException(400, "type 数组元素必须是字符串");
                }
                types.add(item.asText());
            }
        } else {
            throw new BizException(400, "type 必须是字符串或非空字符串数组");
        }
        Set<String> distinct = new LinkedHashSet<>(types);
        for (String type : distinct) {
            if (!ALLOWED_TYPES.contains(type)) {
                throw new BizException(400, "暂不支持 Schema type: " + type);
            }
        }
        return List.copyOf(distinct);
    }

    private List<JsonNode> readEnum(ObjectNode node, List<String> types, boolean nullable) {
        JsonNode enumNode = node.get("enum");
        if (enumNode == null) {
            return List.of();
        }
        if (!enumNode.isArray() || enumNode.isEmpty()) {
            throw new BizException(400, "enum 必须是非空数组");
        }
        List<JsonNode> values = new ArrayList<>();
        for (JsonNode value : enumNode) {
            if (value.isNull() && !nullable) {
                throw new BizException(400, "enum 包含 null 但字段未声明可空");
            }
            if (!value.isNull() && types.stream().noneMatch(type -> matchesType(value, type))) {
                throw new BizException(400, "enum 值与字段 type 不匹配");
            }
            values.add(value.deepCopy());
        }
        return List.copyOf(values);
    }

    private void validateKeywords(ObjectNode node) {
        node.fieldNames().forEachRemaining(keyword -> {
            if (!ALLOWED_KEYWORDS.contains(keyword)) {
                throw new BizException(400, "暂不支持 Schema 关键字: " + keyword);
            }
        });
    }

    private void validateAnnotations(ObjectNode node) {
        JsonNode schema = node.get("$schema");
        if (schema != null && !schema.isTextual()) {
            throw new BizException(400, "$schema 必须是字符串");
        }
        validateText(node, "title", MAX_TITLE_LENGTH);
        validateText(node, "description", MAX_DESCRIPTION_LENGTH);
    }

    private void validateRequired(ObjectNode node, JsonNode propertiesNode) {
        JsonNode requiredNode = node.get("required");
        if (requiredNode == null) {
            return;
        }
        if (!requiredNode.isArray()) {
            throw new BizException(400, "required 必须是字符串数组");
        }
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode item : requiredNode) {
            if (!item.isTextual()) {
                throw new BizException(400, "required 数组元素必须是字符串");
            }
            String key = item.asText();
            if (!propertiesNode.has(key)) {
                throw new BizException(400, "required 引用了不存在的字段: " + key);
            }
            if (!seen.add(key)) {
                throw new BizException(400, "required 包含重复字段: " + key);
            }
        }
    }

    private void validateText(ObjectNode node, String fieldName, int maxLength) {
        JsonNode value = node.get(fieldName);
        if (value == null) {
            return;
        }
        if (!value.isTextual()) {
            throw new BizException(400, fieldName + " 必须是字符串");
        }
        if (value.asText().length() > maxLength) {
            throw new BizException(400, fieldName + " 不能超过 " + maxLength + " 个字符");
        }
    }

    private static boolean matchesType(JsonNode value, String type) {
        return switch (type) {
            case "object" -> value.isObject();
            case "array" -> value.isArray();
            case "string" -> value.isTextual();
            case "number" -> value.isNumber();
            case "integer" -> value.isIntegralNumber();
            case "boolean" -> value.isBoolean();
            case "null" -> value.isNull();
            default -> false;
        };
    }

    private static List<String> appendTrail(List<String> trail, String title) {
        if (title == null || title.isBlank()) {
            return trail;
        }
        List<String> result = new ArrayList<>(trail);
        result.add(title);
        return List.copyOf(result);
    }

    private static List<String> appendArrayPattern(List<String> pattern, String key) {
        List<String> result = new ArrayList<>(pattern);
        if (key != null) {
            result.add(key);
        }
        result.add("*");
        return List.copyOf(result);
    }

    private static String textOrDefault(ObjectNode node, String fieldName, String fallback) {
        JsonNode value = node.get(fieldName);
        return value != null && value.isTextual() && !value.asText().isBlank()
                ? value.asText().strip() : fallback;
    }

    private static String textOrNull(ObjectNode node, String fieldName) {
        JsonNode value = node.get(fieldName);
        return value != null && value.isTextual() && !value.asText().isBlank()
                ? value.asText().strip() : null;
    }

    private static String lastPathToken(String schemaPath) {
        int index = schemaPath.lastIndexOf('/');
        String token = index < 0 ? schemaPath : schemaPath.substring(index + 1);
        return token.isBlank() || "*".equals(token) ? "item" : unescapePointerToken(token);
    }

    private static String displayPath(String schemaPath) {
        return schemaPath.isBlank() ? "/" : schemaPath;
    }

    private static String escapePointerToken(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }

    private static String unescapePointerToken(String token) {
        return token.replace("~1", "/").replace("~0", "~");
    }
}
