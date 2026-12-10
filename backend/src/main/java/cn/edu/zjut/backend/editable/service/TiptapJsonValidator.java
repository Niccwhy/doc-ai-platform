package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.editable.model.EvidenceRef;
import cn.edu.zjut.backend.editable.model.TiptapContent;
import cn.edu.zjut.backend.exception.BizException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 校验 Tiptap/ProseMirror content，并按规范补齐稳定节点 ID 与证据引用。
 */
@Component
@RequiredArgsConstructor
public class TiptapJsonValidator {

    private static final Set<String> NODE_TYPES = Set.of(
            "doc", "paragraph", "heading", "blockquote", "bulletList", "orderedList",
            "listItem", "hardBreak", "text");
    private static final Set<String> BLOCK_TYPES = Set.of(
            "paragraph", "heading", "blockquote", "bulletList", "orderedList");
    private static final Set<String> INLINE_TYPES = Set.of("text", "hardBreak");
    private static final Set<String> ID_BLOCK_TYPES = Set.of(
            "paragraph", "heading", "blockquote", "listItem");
    private static final Set<String> MARK_TYPES = Set.of(
            "bold", "italic", "underline", "strike", "link", "evidence");
    private static final int MAX_DEPTH = 30;
    private static final int MAX_NODES = 10_000;
    private static final int MAX_TEXT_LENGTH = 1_000_000;
    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;

    private final ObjectMapper objectMapper;

    public TiptapContent validateAndPrepare(JsonNode content) {
        if (content == null || !content.isObject()) {
            throw new BizException(400, "活文档 content 必须是 object");
        }
        ObjectNode root = (ObjectNode) content.deepCopy();
        Set<String> nodeIds = new HashSet<>();
        assignIds(root, nodeIds);
        List<EvidenceRef> evidenceRefs = new ArrayList<>();
        Counter counter = new Counter();
        validateNode(root, "doc", 0, counter, evidenceRefs, nodeIds);

        try {
            if (objectMapper.writeValueAsBytes(root).length > MAX_JSON_BYTES) {
                throw new BizException(400, "活文档 JSON 不能超过 2 MB");
            }
        } catch (JsonProcessingException exception) {
            throw new BizException(400, "活文档 JSON 序列化失败", exception);
        }
        return new TiptapContent(root, List.copyOf(evidenceRefs), counter.nodes);
    }

    private void assignIds(ObjectNode node, Set<String> nodeIds) {
        String type = textOrNull(node, "type");
        if (type != null && ID_BLOCK_TYPES.contains(type)) {
            ObjectNode attrs = objectNodeOrCreate(node, "attrs");
            String id = textOrNull(attrs, "id");
            if (!isUuid(id) || nodeIds.contains(id)) {
                id = UUID.randomUUID().toString();
                attrs.put("id", id);
            }
            nodeIds.add(id);
        }
        JsonNode content = node.get("content");
        if (content != null && content.isArray()) {
            for (JsonNode child : content) {
                if (child.isObject()) {
                    assignIds((ObjectNode) child, nodeIds);
                }
            }
        }
    }

    private void validateNode(ObjectNode node, String expectedType, int depth, Counter counter,
                              List<EvidenceRef> evidenceRefs, Set<String> nodeIds) {
        if (depth > MAX_DEPTH) {
            throw new BizException(400, "活文档节点层级不能超过 " + MAX_DEPTH);
        }
        if (++counter.nodes > MAX_NODES) {
            throw new BizException(400, "活文档节点数量不能超过 " + MAX_NODES);
        }
        validateNodeKeys(node);
        String type = textOrNull(node, "type");
        if (type == null || !NODE_TYPES.contains(type)) {
            throw new BizException(400, "不支持的 Tiptap 节点类型: " + type);
        }
        if (expectedType != null && !expectedType.equals(type)) {
            throw new BizException(400, "Tiptap 节点层级不合法: " + type);
        }
        if (!"text".equals(type) && node.has("text")) {
            throw new BizException(400, type + " 节点不能包含 text");
        }
        if (!"text".equals(type) && node.has("marks")) {
            throw new BizException(400, type + " 节点不能包含 marks");
        }
        validateAttrs(node, type, nodeIds);

        switch (type) {
            case "doc" -> validateArrayContent(node, "doc", BLOCK_TYPES, depth, counter,
                    evidenceRefs, nodeIds, false);
            case "paragraph", "heading" -> validateArrayContent(node, type, INLINE_TYPES, depth,
                    counter, evidenceRefs, nodeIds, true);
            case "blockquote" -> validateArrayContent(node, type, BLOCK_TYPES, depth, counter,
                    evidenceRefs, nodeIds, true);
            case "bulletList", "orderedList" -> validateArrayContent(node, type,
                    Set.of("listItem"), depth, counter, evidenceRefs, nodeIds, true);
            case "listItem" -> validateArrayContent(node, type, BLOCK_TYPES, depth, counter,
                    evidenceRefs, nodeIds, true);
            case "hardBreak" -> {
                if (node.has("content") || node.has("text") || node.has("marks")) {
                    throw new BizException(400, "hardBreak 不能包含内容");
                }
            }
            case "text" -> validateText(node, counter, evidenceRefs);
            default -> throw new BizException(400, "不支持的 Tiptap 节点类型: " + type);
        }
    }

    private void validateArrayContent(ObjectNode node, String type, Set<String> allowedChildTypes,
                                      int depth, Counter counter, List<EvidenceRef> evidenceRefs,
                                      Set<String> nodeIds, boolean required) {
        JsonNode content = node.get("content");
        if (content == null || !content.isArray()) {
            if (required) {
                throw new BizException(400, type + " 缺少 content 数组");
            }
            return;
        }
        for (JsonNode child : content) {
            if (!child.isObject()) {
                throw new BizException(400, type + " 的 content 子节点必须是 object");
            }
            String childType = textOrNull((ObjectNode) child, "type");
            if (childType == null || !allowedChildTypes.contains(childType)) {
                throw new BizException(400, type + " 不允许子节点类型: " + childType);
            }
            validateNode((ObjectNode) child, childType, depth + 1, counter, evidenceRefs, nodeIds);
        }
    }

    private void validateText(ObjectNode node, Counter counter, List<EvidenceRef> evidenceRefs) {
        if (node.has("content")) {
            throw new BizException(400, "text 节点不能包含 content");
        }
        String text = textOrNull(node, "text");
        if (text == null || text.isEmpty()) {
            throw new BizException(400, "text 节点必须包含非空 text");
        }
        counter.textLength += text.length();
        if (counter.textLength > MAX_TEXT_LENGTH) {
            throw new BizException(400, "活文档文本长度超过限制");
        }
        JsonNode marks = node.get("marks");
        if (marks == null) {
            return;
        }
        if (!marks.isArray()) {
            throw new BizException(400, "marks 必须是数组");
        }
        Set<String> markTypes = new HashSet<>();
        for (JsonNode mark : marks) {
            if (!mark.isObject()) {
                throw new BizException(400, "mark 必须是 object");
            }
            String markType = textOrNull((ObjectNode) mark, "type");
            if (markType == null || !MARK_TYPES.contains(markType)) {
                throw new BizException(400, "不支持的 Mark 类型: " + markType);
            }
            if (!markTypes.add(markType)) {
                throw new BizException(400, "同一 text 节点不能重复使用 Mark: " + markType);
            }
            validateMark((ObjectNode) mark, markType, evidenceRefs);
        }
    }

    private void validateMark(ObjectNode mark, String markType, List<EvidenceRef> evidenceRefs) {
        JsonNode attrs = mark.get("attrs");
        switch (markType) {
            case "bold", "italic", "underline", "strike" -> {
                if (attrs != null && (!attrs.isObject() || !attrs.isEmpty())) {
                    throw new BizException(400, markType + " Mark 不支持属性");
                }
            }
            case "link" -> {
                ObjectNode linkAttrs = requireAttrs(mark, "link");
                validateOnlyKeys(linkAttrs, Set.of("href"));
                String href = textOrNull(linkAttrs, "href");
                if (href == null || !isSafeLink(href)) {
                    throw new BizException(400, "link href 不合法");
                }
            }
            case "evidence" -> {
                ObjectNode evidenceAttrs = requireAttrs(mark, "evidence");
                validateOnlyKeys(evidenceAttrs, Set.of("refs"));
                JsonNode refs = evidenceAttrs.get("refs");
                if (refs == null || !refs.isArray() || refs.isEmpty()) {
                    throw new BizException(400, "evidence.refs 必须是非空数组");
                }
                Set<EvidenceRef> seen = new HashSet<>();
                for (JsonNode ref : refs) {
                    if (!ref.isObject()) {
                        throw new BizException(400, "evidence ref 必须是 object");
                    }
                    ObjectNode refObject = (ObjectNode) ref;
                    validateOnlyKeys(refObject, Set.of("documentId", "documentVersionId", "blockId"));
                    EvidenceRef evidenceRef = new EvidenceRef(
                            positiveLong(refObject, "documentId"),
                            positiveLong(refObject, "documentVersionId"),
                            positiveLong(refObject, "blockId"));
                    if (!seen.add(evidenceRef)) {
                        throw new BizException(400, "evidence.refs 不能重复");
                    }
                    evidenceRefs.add(evidenceRef);
                }
            }
            default -> throw new BizException(400, "不支持的 Mark 类型: " + markType);
        }
    }

    private void validateAttrs(ObjectNode node, String type, Set<String> nodeIds) {
        JsonNode attrs = node.get("attrs");
        Set<String> allowed = switch (type) {
            case "paragraph", "blockquote", "listItem" -> Set.of("id");
            case "heading" -> Set.of("id", "level");
            case "orderedList" -> Set.of("start");
            default -> Set.of();
        };
        if (attrs != null) {
            if (!attrs.isObject()) {
                throw new BizException(400, "attrs 必须是 object");
            }
            if (allowed.isEmpty()) {
                throw new BizException(400, type + " 不支持 attrs");
            }
            validateOnlyKeys((ObjectNode) attrs, allowed);
        }
        if (ID_BLOCK_TYPES.contains(type)) {
            String id = attrs == null ? null : textOrNull((ObjectNode) attrs, "id");
            if (!isUuid(id) || !nodeIds.contains(id)) {
                throw new BizException(400, type + " 缺少合法节点 id");
            }
        }
        if ("heading".equals(type)) {
            JsonNode level = attrs == null ? null : attrs.get("level");
            if (level == null || !level.isIntegralNumber()
                    || level.asInt() < 1 || level.asInt() > 6) {
                throw new BizException(400, "heading.level 必须在 1 到 6 之间");
            }
        }
        if ("orderedList".equals(type) && attrs != null && attrs.has("start")) {
            JsonNode start = attrs.get("start");
            if (!start.isIntegralNumber() || start.asInt() < 1) {
                throw new BizException(400, "orderedList.start 必须是正整数");
            }
        }
    }

    private void validateNodeKeys(ObjectNode node) {
        validateOnlyKeys(node, Set.of("type", "attrs", "content", "text", "marks"));
    }

    private static void validateOnlyKeys(ObjectNode node, Set<String> allowed) {
        node.fieldNames().forEachRemaining(key -> {
            if (!allowed.contains(key)) {
                throw new BizException(400, "不支持的字段: " + key);
            }
        });
    }

    private static ObjectNode requireAttrs(ObjectNode mark, String type) {
        JsonNode attrs = mark.get("attrs");
        if (attrs == null || !attrs.isObject()) {
            throw new BizException(400, type + " Mark 缺少 attrs");
        }
        return (ObjectNode) attrs;
    }

    private static ObjectNode objectNodeOrCreate(ObjectNode parent, String field) {
        JsonNode existing = parent.get(field);
        if (existing == null) {
            return parent.putObject(field);
        }
        if (!existing.isObject()) {
            throw new BizException(400, field + " 必须是 object");
        }
        return (ObjectNode) existing;
    }

    private static String textOrNull(ObjectNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private static Long positiveLong(ObjectNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isIntegralNumber() || value.asLong() <= 0) {
            throw new BizException(400, "evidence ref 字段必须是正整数: " + field);
        }
        return value.asLong();
    }

    private static boolean isUuid(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean isSafeLink(String href) {
        try {
            URI uri = URI.create(href);
            String scheme = uri.getScheme();
            return scheme != null
                    && (scheme.equalsIgnoreCase("http")
                    || scheme.equalsIgnoreCase("https")
                    || scheme.equalsIgnoreCase("mailto"));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static final class Counter {
        private int nodes;
        private int textLength;
    }
}
