package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.ai.service.AiChatService;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.EvidenceBlock;
import cn.edu.zjut.backend.extract.dto.FieldEvidence;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.extract.model.FieldQuery;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.extract.model.ValidatedExtractResponse;
import cn.edu.zjut.backend.rag.dto.RagQueryResult;
import cn.edu.zjut.backend.rag.dto.RetrievedEvidence;
import cn.edu.zjut.backend.rag.service.RagService;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskLogWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EXTRACT_FILL P1 的异步执行编排。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractExecutionService {

    private static final int RAG_QUERY_BATCH_SIZE = 8;
    private static final int RAG_TOP_K = 5;
    private static final int MAX_ERROR_LENGTH = 1000;

    private final TaskMapper taskMapper;
    private final ExtractSchemaMapper schemaMapper;
    private final SchemaValidator schemaValidator;
    private final ExtractQueryBuilder queryBuilder;
    private final RagService ragService;
    private final ExtractPromptBuilder promptBuilder;
    private final ExtractResponseValidator responseValidator;
    private final ExtractResultPersistenceService persistenceService;
    private final AiChatService aiChatService;
    private final TaskLogWriter taskLogWriter;
    private final ObjectMapper objectMapper;

    @Async("taskExecutor")
    public void executeAsync(Long taskId, Long operatorId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null || !"PROCESSING".equals(task.getStatus())) {
            return;
        }
        try {
            if (task.getSchemaId() == null) {
                throw new BizException(400, "任务未关联 Schema");
            }
            ExtractSchema schema = schemaMapper.selectById(task.getSchemaId());
            if (schema == null || !task.getDeptId().equals(schema.getDeptId())) {
                throw new BizException(404, "任务关联的 Schema 不存在");
            }
            SchemaModel model = schemaValidator.validateAndNormalize(
                    objectMapper.readTree(schema.getSchemaJson()));
            List<FieldQuery> fieldQueries = queryBuilder.build(model);
            Map<String, List<EvidenceBlock>> evidenceByPath = retrieveEvidence(taskId, fieldQueries);
            List<FieldEvidence> fieldEvidence = fieldQueries.stream()
                    .map(query -> new FieldEvidence(
                            query.field().schemaPath(),
                            evidenceByPath.getOrDefault(query.field().schemaPath(), List.of())))
                    .toList();

            String rawResponse = aiChatService.generateText(
                    promptBuilder.systemPrompt(),
                    promptBuilder.userPrompt(model.normalizedJson(), schema.getPromptText(), fieldEvidence));
            ValidatedExtractResponse response = responseValidator.validate(rawResponse, model, evidenceByPath);
            int resultCount = persistenceService.save(taskId, response);
            finish(taskId, "COMPLETED", operatorId,
                    completionDetail(resultCount, response.warnings()));
        } catch (Exception exception) {
            log.error("EXTRACT_FILL 任务执行失败，taskId={}", taskId, exception);
            finish(taskId, "FAILED", operatorId, failureDetail(exception));
        }
    }

    /**
     * 异步任务提交失败时的兜底，确保任务不会卡在 PROCESSING。
     */
    public void failSubmission(Long taskId, Long operatorId, String message) {
        log.error("EXTRACT_FILL 异步任务提交失败，taskId={}, message={}", taskId, message);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", "PROCESSING");
        detail.put("to", "FAILED");
        detail.put("trigger", "EXECUTE");
        detail.put("error", truncate(message));
        finish(taskId, "FAILED", operatorId, detail);
    }

    private Map<String, List<EvidenceBlock>> retrieveEvidence(Long taskId, List<FieldQuery> fieldQueries) {
        Map<String, List<EvidenceBlock>> evidenceByPath = new LinkedHashMap<>();
        fieldQueries.forEach(query -> evidenceByPath.put(query.field().schemaPath(), new ArrayList<>()));

        for (List<FieldQuery> batch : ExtractQueryBuilder.partition(fieldQueries, RAG_QUERY_BATCH_SIZE)) {
            List<String> queries = batch.stream().map(FieldQuery::query).toList();
            List<RagQueryResult> results = ragService.retrieveForTask(taskId, queries, RAG_TOP_K);
            if (results.size() != batch.size()) {
                throw new BizException(502, "RAG 返回结果数量与查询数量不一致");
            }
            for (int index = 0; index < batch.size(); index++) {
                FieldQuery fieldQuery = batch.get(index);
                List<EvidenceBlock> blocks = results.get(index).results().stream()
                        .map(ExtractExecutionService::toEvidenceBlock)
                        .toList();
                evidenceByPath.get(fieldQuery.field().schemaPath()).addAll(dedupe(blocks));
            }
        }
        evidenceByPath.replaceAll((path, blocks) -> List.copyOf(blocks));
        return evidenceByPath;
    }

    private static List<EvidenceBlock> dedupe(List<EvidenceBlock> blocks) {
        Map<Long, EvidenceBlock> unique = new LinkedHashMap<>();
        for (EvidenceBlock block : blocks) {
            unique.putIfAbsent(block.blockId(), block);
        }
        return List.copyOf(unique.values());
    }

    private static EvidenceBlock toEvidenceBlock(RetrievedEvidence evidence) {
        return new EvidenceBlock(
                evidence.getBlockId(),
                evidence.getDocumentId(),
                evidence.getDocumentVersionId(),
                evidence.getFileName(),
                evidence.getBlockIndex(),
                evidence.getBlockType(),
                evidence.getContent());
    }

    private void finish(Long taskId, String status, Long operatorId, Map<String, Object> detail) {
        int updated = taskMapper.finishExtraction(taskId, status, LocalDateTime.now());
        if (updated == 0) {
            log.warn("任务状态已变化，跳过完成状态更新，taskId={}, targetStatus={}", taskId, status);
            return;
        }
        taskLogWriter.write(taskId, operatorId, "STATUS_CHANGE", detail);
    }

    private static Map<String, Object> completionDetail(int resultCount, List<String> warnings) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", "PROCESSING");
        detail.put("to", "COMPLETED");
        detail.put("trigger", "EXECUTE");
        detail.put("resultCount", resultCount);
        detail.put("warnings", warnings);
        return detail;
    }

    private static Map<String, Object> failureDetail(Exception exception) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", "PROCESSING");
        detail.put("to", "FAILED");
        detail.put("trigger", "EXECUTE");
        detail.put("error", truncate(exception.getMessage() == null
                ? exception.getClass().getSimpleName() : exception.getMessage()));
        return detail;
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_ERROR_LENGTH);
    }
}
