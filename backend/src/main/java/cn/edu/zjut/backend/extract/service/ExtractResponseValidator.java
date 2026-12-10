package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.EvidenceBlock;
import cn.edu.zjut.backend.extract.model.SchemaField;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.extract.model.ValidatedExtractResponse;
import cn.edu.zjut.backend.extract.model.ValidatedResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 解析并严格校验 P1 模型输出；模型返回的任何路径、类型和证据都不能直接信任。
 */
@Component
@RequiredArgsConstructor
public class ExtractResponseValidator {

    private static final Set<String> ALLOWED_STATUSES = Set.of("FOUND", "NOT_FOUND", "AMBIGUOUS");
    private static final int MAX_WARNINGS = 100;

    private final ObjectMapper objectMapper;
    private final SchemaValidator schemaValidator;

    public ValidatedExtractResponse validate(String rawResponse, SchemaModel model,
                                             Map<String, List<EvidenceBlock>> evidenceByPath) {
        JsonNode root = readRoot(rawResponse);
        JsonNode resultsNode = root.get("results");
        if (resultsNode == null || !resultsNode.isArray()) {
            throw new BizException(502, "AI 返回缺少 results 数组");
        }

        Map<String, Set<Long>> allowedEvidence = buildAllowedEvidence(evidenceByPath);
        Map<Long, Long> blockDocuments = buildBlockDocuments(evidenceByPath);
        List<String> warnings = readWarnings(root);
        Map<String, ValidatedResult> results = new LinkedHashMap<>();

        for (JsonNode item : resultsNode) {
            if (!item.isObject()) {
                throw new BizException(502, "AI 返回的 results 元素必须是对象");
            }
            String schemaPath = requiredText(item, "schemaPath");
            SchemaField field = model.findField(schemaPath);
            if (field == null) {
                throw new BizException(502, "AI 返回了 Schema 未定义的字段路径: " + schemaPath);
            }
            String instancePath = requiredText(item, "instancePath", true);
            schemaValidator.validateInstancePath(field, instancePath);

            String status = requiredText(item, "status");
            if (!ALLOWED_STATUSES.contains(status)) {
                throw new BizException(502, "AI 返回了非法 status: " + status);
            }
            JsonNode value = item.has("value")
                    ? item.get("value").deepCopy()
                    : NullNode.getInstance();
            BigDecimal confidence = readConfidence(item);
            List<Long> evidenceBlockIds = readEvidenceIds(item);

            Set<Long> allowedForField = allowedEvidence.getOrDefault(schemaPath, Set.of());
            for (Long blockId : evidenceBlockIds) {
                if (!allowedForField.contains(blockId)) {
                    throw new BizException(502,
                            "AI 引用了字段未提供的证据块: " + schemaPath + " -> " + blockId);
                }
            }
            validateStatusContract(field, status, value, confidence, evidenceBlockIds);

            Long documentId = evidenceBlockIds.isEmpty()
                    ? null : blockDocuments.get(evidenceBlockIds.getFirst());
            ValidatedResult result = new ValidatedResult(
                    schemaPath, instancePath, value, status, confidence, evidenceBlockIds, documentId);
            String key = resultKey(schemaPath, instancePath);
            if (results.putIfAbsent(key, result) != null) {
                throw new BizException(502, "AI 返回了重复的字段结果: " + schemaPath + " " + instancePath);
            }
        }

        fillMissingLeafFields(model, results, warnings);
        return new ValidatedExtractResponse(List.copyOf(results.values()), List.copyOf(warnings));
    }

    private void fillMissingLeafFields(SchemaModel model, Map<String, ValidatedResult> results,
                                       List<String> warnings) {
        Set<String> returnedPaths = new HashSet<>();
        results.values().forEach(result -> returnedPaths.add(result.schemaPath()));
        for (SchemaField field : model.leaves().values()) {
            if (field.instancePattern().isEmpty()) {
                String key = resultKey(field.schemaPath(), "");
                if (!results.containsKey(key)) {
                    results.put(key, new ValidatedResult(
                            field.schemaPath(), "", NullNode.getInstance(), "NOT_FOUND",
                            null, List.of(), null));
                    warnings.add("字段未返回，按 NOT_FOUND 处理: " + field.schemaPath());
                }
            } else if (!returnedPaths.contains(field.schemaPath())) {
                warnings.add("数组字段未返回任何实例: " + field.schemaPath());
            }
        }
    }

    private void validateStatusContract(SchemaField field, String status, JsonNode value,
                                        BigDecimal confidence, List<Long> evidenceBlockIds) {
        boolean valueIsNull = value == null || value.isNull();
        switch (status) {
            case "NOT_FOUND" -> {
                if (!valueIsNull) {
                    throw new BizException(502, "NOT_FOUND 的 value 必须为 null: " + field.schemaPath());
                }
                if (confidence != null) {
                    throw new BizException(502, "NOT_FOUND 的 confidence 必须为 null: " + field.schemaPath());
                }
                if (!evidenceBlockIds.isEmpty()) {
                    throw new BizException(502, "NOT_FOUND 不能携带证据: " + field.schemaPath());
                }
            }
            case "AMBIGUOUS" -> {
                if (!valueIsNull) {
                    throw new BizException(502, "AMBIGUOUS 的 value 必须为 null: " + field.schemaPath());
                }
                if (confidence == null) {
                    throw new BizException(502, "AMBIGUOUS 必须提供 confidence: " + field.schemaPath());
                }
                if (evidenceBlockIds.isEmpty()) {
                    throw new BizException(502, "AMBIGUOUS 必须提供证据: " + field.schemaPath());
                }
            }
            case "FOUND" -> {
                if (valueIsNull) {
                    throw new BizException(502, "FOUND 的 value 不能为 null: " + field.schemaPath());
                }
                if (confidence == null) {
                    throw new BizException(502, "FOUND 必须提供 confidence: " + field.schemaPath());
                }
                if (evidenceBlockIds.isEmpty()) {
                    throw new BizException(502, "FOUND 必须提供证据: " + field.schemaPath());
                }
                schemaValidator.validateValue(field, value);
            }
            default -> throw new BizException(502, "非法抽取状态: " + status);
        }
    }

    private JsonNode readRoot(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new BizException(502, "AI 未返回有效内容");
        }
        String json = extractJsonObject(rawResponse);
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw new BizException(502, "AI 返回内容必须是 JSON 对象");
            }
            return root;
        } catch (JsonProcessingException exception) {
            throw new BizException(502, "AI 返回 JSON 解析失败", exception);
        }
    }

    private static String extractJsonObject(String rawResponse) {
        String text = rawResponse.strip();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd > 0) {
                text = text.substring(firstLineEnd + 1).strip();
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3).strip();
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new BizException(502, "AI 返回内容不是 JSON 对象");
        }
        return text.substring(start, end + 1);
    }

    private List<String> readWarnings(JsonNode root) {
        JsonNode warningsNode = root.get("warnings");
        List<String> warnings = new ArrayList<>();
        if (warningsNode == null || warningsNode.isNull()) {
            return warnings;
        }
        if (!warningsNode.isArray()) {
            throw new BizException(502, "AI 返回的 warnings 必须是数组");
        }
        for (JsonNode warning : warningsNode) {
            if (!warning.isTextual()) {
                throw new BizException(502, "AI 返回的 warnings 元素必须是字符串");
            }
            if (warnings.size() < MAX_WARNINGS) {
                warnings.add(warning.asText());
            }
        }
        return warnings;
    }

    private static String requiredText(JsonNode node, String fieldName) {
        return requiredText(node, fieldName, false);
    }

    private static String requiredText(JsonNode node, String fieldName, boolean allowBlank) {
        JsonNode value = node.get(fieldName);
        if (value == null || !value.isTextual()) {
            throw new BizException(502, "AI 返回缺少字符串字段: " + fieldName);
        }
        String text = value.asText();
        if (!allowBlank && text.isBlank()) {
            throw new BizException(502, "AI 返回的字段不能为空: " + fieldName);
        }
        return text;
    }

    private static BigDecimal readConfidence(JsonNode item) {
        JsonNode node = item.get("confidence");
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            throw new BizException(502, "confidence 必须是数值");
        }
        double value = node.asDouble();
        if (!Double.isFinite(value) || value < 0 || value > 1) {
            throw new BizException(502, "confidence 必须在 0 到 1 之间");
        }
        return BigDecimal.valueOf(value);
    }

    private static List<Long> readEvidenceIds(JsonNode item) {
        JsonNode node = item.get("evidenceBlockIds");
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new BizException(502, "evidenceBlockIds 必须是数组");
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (JsonNode value : node) {
            if (!value.isIntegralNumber()) {
                throw new BizException(502, "evidenceBlockIds 只能包含整数");
            }
            long blockId = value.asLong();
            if (blockId <= 0) {
                throw new BizException(502, "evidenceBlockIds 必须是正数");
            }
            ids.add(blockId);
        }
        return List.copyOf(ids);
    }

    private static Map<String, Set<Long>> buildAllowedEvidence(
            Map<String, List<EvidenceBlock>> evidenceByPath) {
        Map<String, Set<Long>> allowed = new LinkedHashMap<>();
        evidenceByPath.forEach((schemaPath, blocks) -> {
            Set<Long> ids = new LinkedHashSet<>();
            for (EvidenceBlock block : blocks) {
                ids.add(block.blockId());
            }
            allowed.put(schemaPath, Set.copyOf(ids));
        });
        return allowed;
    }

    private static Map<Long, Long> buildBlockDocuments(Map<String, List<EvidenceBlock>> evidenceByPath) {
        Map<Long, Long> documents = new LinkedHashMap<>();
        evidenceByPath.values().forEach(blocks -> blocks.forEach(
                block -> documents.putIfAbsent(block.blockId(), block.documentId())));
        return documents;
    }

    private static String resultKey(String schemaPath, String instancePath) {
        return schemaPath + "\u0000" + instancePath;
    }
}
