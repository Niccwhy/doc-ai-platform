package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.ai.service.AiChatService;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.editable.model.EvidenceRef;
import cn.edu.zjut.backend.editable.model.StaleRef;
import cn.edu.zjut.backend.editable.model.StaleScanResult;
import cn.edu.zjut.backend.editable.model.TiptapContent;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.rag.dto.RagQueryResult;
import cn.edu.zjut.backend.rag.dto.RetrievedEvidence;
import cn.edu.zjut.backend.rag.service.RagService;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * EDIT_DOC 的 P2-P6 同步编排：规划、检索、生成、diff 编辑与 RERUN。
 */
@Service
@RequiredArgsConstructor
public class EditableAiService {

    private static final int RAG_TOP_K = 5;
    private static final int MAX_QUERIES = 8;
    private static final int MAX_QUERY_LENGTH = 2000;

    private final AiChatService aiChatService;
    private final RagService ragService;
    private final EditablePromptBuilder promptBuilder;
    private final CanonicalJsonSerializer canonicalJsonSerializer;
    private final UnifiedDiffApplier unifiedDiffApplier;
    private final TiptapJsonValidator tiptapJsonValidator;
    private final EditableEvidenceService evidenceService;
    private final TaskDocumentRelMapper taskDocumentRelMapper;
    private final DocumentMapper documentMapper;
    private final ObjectMapper objectMapper;

    public TiptapContent generate(Long taskId, Long deptId, String title, String command) {
        ObjectNode emptyDoc = objectMapper.createObjectNode();
        emptyDoc.put("type", "doc");
        emptyDoc.putArray("content");
        String baseJson = canonicalJsonSerializer.serialize(emptyDoc);

        RetrievalPlan plan = plan(title, baseJson, command);
        List<RetrievedEvidence> evidence = retrieve(taskId, plan.queries());
        String raw = aiChatService.generateText(
                promptBuilder.p3System(),
                promptBuilder.p3User(title, writeEvidence(evidence), command));
        JsonNode content = parseJsonObject(raw, "生成结果");
        TiptapContent validated = tiptapJsonValidator.validateAndPrepare(content);
        evidenceService.validateAuthorized(taskId, deptId, validated.evidenceRefs());
        return validated;
    }

    public TiptapContent edit(Long taskId, Long deptId, String title, Long baseVersionId,
                              ObjectNode baseContent, String command) {
        String baseJson = ensureTrailingNewline(canonicalJsonSerializer.serialize(baseContent));
        RetrievalPlan plan = plan(title, baseJson, command);
        List<RetrievedEvidence> evidence = retrieve(taskId, plan.queries());
        String raw = aiChatService.generateText(
                promptBuilder.p4System(),
                promptBuilder.p4User(baseVersionId, writeEvidence(evidence), baseJson, command));
        String patch = readPatch(raw);
        String patched = unifiedDiffApplier.apply(baseJson, patch);
        JsonNode content = parseJsonObject(patched, "编辑结果");
        TiptapContent validated = tiptapJsonValidator.validateAndPrepare(content);
        evidenceService.validateAuthorized(taskId, deptId, validated.evidenceRefs());
        return validated;
    }

    public TiptapContent rerun(Long taskId, Long deptId, Long baseVersionId, ObjectNode baseContent) {
        StaleScanResult scan = evidenceService.scanStale(taskId, baseContent);
        if (scan.staleRefs().isEmpty()) {
            throw new BizException(409, "当前活文档没有过时证据");
        }
        String workJson = ensureTrailingNewline(canonicalJsonSerializer.serialize(scan.workContent()));
        String currentVersionsJson = writeCurrentSourceVersions(taskId);
        String p5Raw = aiChatService.generateText(
                promptBuilder.p5System(),
                promptBuilder.p5User(currentVersionsJson, workJson));
        Map<String, List<String>> queriesByPath = readQueriesByEvidence(
                p5Raw, scan.staleRefs());

        String evidenceByPathJson = retrieveByEvidence(taskId, queriesByPath);
        String p6Raw = aiChatService.generateText(
                promptBuilder.p6System(),
                promptBuilder.p6User(baseVersionId, evidenceByPathJson, workJson));
        String patch = readPatch(p6Raw);
        String patched = unifiedDiffApplier.apply(workJson, patch);
        JsonNode patchedContent = parseJsonObject(patched, "RERUN 结果");
        removeStaleMarkers(patchedContent);
        TiptapContent validated = tiptapJsonValidator.validateAndPrepare(patchedContent);
        evidenceService.validateAuthorized(taskId, deptId, validated.evidenceRefs());
        return validated;
    }

    private RetrievalPlan plan(String title, String baseJson, String command) {
        String raw = aiChatService.generateText(
                promptBuilder.p2System(),
                promptBuilder.p2User(title, baseJson, command));
        JsonNode root = parseJsonObject(raw, "检索计划");
        String action = text(root, "action");
        if (!"EDIT_ONLY".equals(action) && !"RETRIEVE".equals(action)) {
            throw new BizException(502, "检索计划 action 非法: " + action);
        }
        JsonNode queriesNode = root.get("queries");
        if (queriesNode == null || !queriesNode.isArray()) {
            throw new BizException(502, "检索计划缺少 queries 数组");
        }
        List<String> queries = new ArrayList<>();
        for (JsonNode query : queriesNode) {
            if (!query.isTextual()) {
                throw new BizException(502, "检索计划 query 必须是字符串");
            }
            String text = query.asText().strip();
            if (text.isEmpty() || text.length() > MAX_QUERY_LENGTH) {
                throw new BizException(502, "检索计划 query 为空或超长");
            }
            queries.add(text);
        }
        if ("EDIT_ONLY".equals(action) && !queries.isEmpty()) {
            throw new BizException(502, "EDIT_ONLY 不能包含查询");
        }
        if ("RETRIEVE".equals(action) && (queries.isEmpty() || queries.size() > MAX_QUERIES)) {
            throw new BizException(502, "RETRIEVE 查询数量必须在 1 到 8 之间");
        }
        return new RetrievalPlan(action, List.copyOf(queries));
    }

    private List<RetrievedEvidence> retrieve(Long taskId, List<String> queries) {
        if (queries.isEmpty()) {
            return List.of();
        }
        Map<Long, RetrievedEvidence> unique = new LinkedHashMap<>();
        for (RagQueryResult result : ragService.retrieveForTask(taskId, queries, RAG_TOP_K)) {
            for (RetrievedEvidence evidence : result.results()) {
                unique.putIfAbsent(evidence.getBlockId(), evidence);
            }
        }
        return List.copyOf(unique.values());
    }

    private String retrieveByEvidence(Long taskId, Map<String, List<String>> queriesByPath) {
        ArrayNode groups = objectMapper.createArrayNode();
        for (Map.Entry<String, List<String>> entry : queriesByPath.entrySet()) {
            List<RetrievedEvidence> evidence = retrieve(taskId, entry.getValue());
            ObjectNode group = groups.addObject();
            group.put("evidencePath", entry.getKey());
            group.set("evidenceBlocks", evidenceArray(evidence));
        }
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(groups);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "RERUN 证据序列化失败", exception);
        }
    }

    private Map<String, List<String>> readQueriesByEvidence(String raw, List<StaleRef> staleRefs) {
        JsonNode root = parseJsonObject(raw, "RERUN 查询");
        JsonNode groups = root.get("queriesByEvidence");
        if (groups == null || !groups.isArray() || groups.isEmpty()) {
            throw new BizException(502, "RERUN 查询缺少 queriesByEvidence");
        }
        Set<String> allowedPaths = new LinkedHashSet<>();
        staleRefs.forEach(ref -> allowedPaths.add(ref.evidencePath()));

        Map<String, List<String>> result = new LinkedHashMap<>();
        for (JsonNode group : groups) {
            if (!group.isObject()) {
                throw new BizException(502, "queriesByEvidence 元素必须是对象");
            }
            String evidencePath = text(group, "evidencePath");
            if (evidencePath == null || !allowedPaths.contains(evidencePath)) {
                throw new BizException(502, "RERUN 返回了未知 evidencePath: " + evidencePath);
            }
            if (result.containsKey(evidencePath)) {
                throw new BizException(502, "RERUN 返回了重复 evidencePath: " + evidencePath);
            }
            JsonNode queriesNode = group.get("queries");
            if (queriesNode == null || !queriesNode.isArray()) {
                throw new BizException(502, "RERUN 查询缺少 queries 数组");
            }
            List<String> queries = new ArrayList<>();
            for (JsonNode query : queriesNode) {
                if (!query.isTextual()) {
                    throw new BizException(502, "RERUN query 必须是字符串");
                }
                String text = query.asText().strip();
                if (text.isEmpty() || text.length() > MAX_QUERY_LENGTH) {
                    throw new BizException(502, "RERUN query 为空或超长");
                }
                queries.add(text);
            }
            if (queries.isEmpty() || queries.size() > 3) {
                throw new BizException(502, "每个过时证据必须生成 1 到 3 条查询");
            }
            result.put(evidencePath, List.copyOf(queries));
        }
        if (result.isEmpty()) {
            throw new BizException(502, "RERUN 没有生成任何查询");
        }
        return result;
    }

    private String readPatch(String raw) {
        JsonNode root = parseJsonObject(raw, "补丁");
        String patch = text(root, "patch");
        if (!StringUtils.hasText(patch)) {
            throw new BizException(409, "AI 未生成可应用的补丁");
        }
        return patch;
    }

    private JsonNode parseJsonObject(String raw, String label) {
        String json = extractJsonObject(raw);
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw new BizException(502, label + "必须是 JSON 对象");
            }
            return root;
        } catch (JsonProcessingException exception) {
            throw new BizException(502, label + " JSON 解析失败", exception);
        }
    }

    private static String extractJsonObject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BizException(502, "AI 未返回有效内容");
        }
        String text = raw.strip();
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

    private String writeEvidence(List<RetrievedEvidence> evidence) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(evidenceArray(evidence));
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "检索证据序列化失败", exception);
        }
    }

    private ArrayNode evidenceArray(List<RetrievedEvidence> evidence) {
        ArrayNode array = objectMapper.createArrayNode();
        for (RetrievedEvidence item : evidence) {
            ObjectNode node = array.addObject();
            node.put("blockId", item.getBlockId());
            node.put("documentId", item.getDocumentId());
            node.put("documentVersionId", item.getDocumentVersionId());
            node.put("fileName", item.getFileName());
            node.put("blockIndex", item.getBlockIndex());
            node.put("blockType", item.getBlockType());
            node.put("content", item.getContent());
        }
        return array;
    }

    private String writeCurrentSourceVersions(Long taskId) {
        List<TaskDocumentRel> relations = taskDocumentRelMapper.selectList(
                new LambdaQueryWrapper<TaskDocumentRel>().eq(TaskDocumentRel::getTaskId, taskId));
        ArrayNode array = objectMapper.createArrayNode();
        for (TaskDocumentRel relation : relations) {
            Document document = documentMapper.selectById(relation.getDocumentId());
            ObjectNode node = array.addObject();
            node.put("documentId", relation.getDocumentId());
            node.put("documentVersionId", relation.getDocumentVersionId());
            node.put("fileName", document == null ? null : document.getFileName());
        }
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(array);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "当前源文件版本序列化失败", exception);
        }
    }

    private static void removeStaleMarkers(JsonNode node) {
        if (node.isObject()) {
            ((ObjectNode) node).remove("isStale");
            node.forEach(EditableAiService::removeStaleMarkers);
        } else if (node.isArray()) {
            node.forEach(EditableAiService::removeStaleMarkers);
        }
    }

    private static String ensureTrailingNewline(String text) {
        return text.endsWith("\n") ? text : text + "\n";
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private record RetrievalPlan(String action, List<String> queries) {
    }
}
