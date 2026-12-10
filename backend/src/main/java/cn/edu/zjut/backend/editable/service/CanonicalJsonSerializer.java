package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.exception.BizException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 固定 Tiptap JSON 的序列化格式：键排序、两空格缩进、LF 换行。
 */
@Component
@RequiredArgsConstructor
public class CanonicalJsonSerializer {

    private final ObjectMapper objectMapper;

    public String serialize(JsonNode node) {
        try {
            DefaultPrettyPrinter printer = new DefaultPrettyPrinter();
            DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
            printer.indentObjectsWith(indenter);
            printer.indentArraysWith(indenter);
            return objectMapper.copy()
                    .writer(printer)
                    .writeValueAsString(sort(node));
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "Tiptap JSON 序列化失败", exception);
        }
    }

    public JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            throw new BizException(400, "JSON 内容不能为空");
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new BizException(400, "JSON 解析失败", exception);
        }
    }

    public ObjectNode wrapEnvelope(JsonNode content) {
        ObjectNode envelope = objectMapper.createObjectNode();
        envelope.put("schemaVersion", 1);
        envelope.put("editor", "tiptap");
        envelope.set("content", content);
        return envelope;
    }

    public JsonNode unwrapContent(JsonNode envelope) {
        if (envelope == null || !envelope.isObject()) {
            throw new BizException(400, "活文档 envelope 必须是 object");
        }
        JsonNode schemaVersion = envelope.get("schemaVersion");
        if (schemaVersion == null || !schemaVersion.isInt() || schemaVersion.asInt() != 1) {
            throw new BizException(400, "不支持的 schemaVersion");
        }
        JsonNode editor = envelope.get("editor");
        if (editor == null || !editor.isTextual() || !"tiptap".equals(editor.asText())) {
            throw new BizException(400, "不支持的 editor");
        }
        JsonNode content = envelope.get("content");
        if (content == null || !content.isObject()) {
            throw new BizException(400, "活文档缺少 content");
        }
        return content;
    }

    private JsonNode sort(JsonNode node) {
        if (node.isObject()) {
            List<String> names = new ArrayList<>();
            node.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            ObjectNode result = objectMapper.createObjectNode();
            for (String name : names) {
                result.set(name, sort(node.get(name)));
            }
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = objectMapper.createArrayNode();
            node.forEach(child -> result.add(sort(child)));
            return result;
        }
        return node.deepCopy();
    }
}
