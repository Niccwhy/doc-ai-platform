package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.ExtractEvidenceResponse;
import cn.edu.zjut.backend.extract.dto.ExtractEvidenceRow;
import cn.edu.zjut.backend.extract.dto.ExtractResultResponse;
import cn.edu.zjut.backend.extract.dto.UpdateExtractResultRequest;
import cn.edu.zjut.backend.extract.entity.ExtractResult;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractResultMapper;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.extract.model.SchemaField;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 抽取结果查询与人工修改。
 */
@Service
@RequiredArgsConstructor
public class ExtractResultService {

    private static final Set<String> EDITABLE_TASK_STATUSES = Set.of("COMPLETED", "FAILED");

    private final TaskMapper taskMapper;
    private final ExtractResultMapper resultMapper;
    private final ExtractSchemaMapper schemaMapper;
    private final SchemaValidator schemaValidator;
    private final ObjectMapper objectMapper;

    public List<ExtractResultResponse> getResults(Long taskId) {
        requireTaskForView(taskId);
        List<ExtractResult> results = resultMapper.selectByTask(taskId);
        Map<Long, List<ExtractEvidenceResponse>> evidenceByResult =
                resultMapper.selectEvidenceByTask(taskId).stream()
                        .collect(Collectors.groupingBy(
                                ExtractEvidenceRow::getResultId,
                                LinkedHashMap::new,
                                Collectors.mapping(this::toEvidence, Collectors.toList())));
        return results.stream()
                .map(result -> new ExtractResultResponse(
                        result.getId(),
                        result.getSchemaPath(),
                        result.getInstancePath(),
                        readJson(result.getValueJson()),
                        result.getStatus(),
                        result.getConfidence(),
                        result.getIsModified(),
                        result.getDocumentId(),
                        evidenceByResult.getOrDefault(result.getId(), List.of())))
                .toList();
    }

    @Transactional
    public void updateResult(Long taskId, Long resultId, UpdateExtractResultRequest request) {
        Task task = requireTaskForView(taskId);
        if (!EDITABLE_TASK_STATUSES.contains(task.getStatus())) {
            throw new BizException(409, "任务当前状态不允许修改抽取结果");
        }
        ExtractResult result = resultMapper.selectOne(new LambdaQueryWrapper<ExtractResult>()
                .eq(ExtractResult::getId, resultId)
                .eq(ExtractResult::getTaskId, taskId));
        if (result == null) {
            throw new BizException(404, "抽取结果不存在");
        }

        ExtractSchema schema = schemaMapper.selectById(task.getSchemaId());
        if (schema == null) {
            throw new BizException(404, "任务关联的 Schema 不存在");
        }
        SchemaModel model = schemaValidator.validateAndNormalize(readJson(schema.getSchemaJson()));
        SchemaField field = model.findField(result.getSchemaPath());
        if (field == null) {
            throw new BizException(409, "抽取结果对应的字段已不在 Schema 中");
        }

        JsonNode value = request.value();
        schemaValidator.validateValue(field, value);
        String status = value == null || value.isNull() ? "NOT_FOUND" : "FOUND";
        String valueJson = value == null || value.isNull() ? null : writeJson(value);
        resultMapper.updateManualValue(taskId, resultId, valueJson, status);
    }

    private Task requireTaskForView(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        if (taskId == null || taskId <= 0) {
            throw new BizException(400, "taskId 无效");
        }
        Task task = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getId, taskId)
                .eq(Task::getDeptId, user.deptId()));
        if (task == null) {
            throw new BizException(404, "任务不存在或不属于当前部门");
        }
        if ("PROCESSOR".equals(user.role())
                && (task.getAssigneeId() == null || !task.getAssigneeId().equals(user.userId()))) {
            throw new BizException(403, "无权访问该任务");
        }
        return task;
    }

    private ExtractEvidenceResponse toEvidence(ExtractEvidenceRow row) {
        return new ExtractEvidenceResponse(
                row.getBlockId(),
                row.getDocumentId(),
                row.getDocumentVersionId(),
                row.getFileName(),
                row.getBlockIndex(),
                row.getBlockType(),
                row.getContent(),
                readJson(row.getSourceLocationJson()));
    }

    private JsonNode readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "抽取结果数据损坏", exception);
        }
    }

    private String writeJson(JsonNode value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "抽取结果序列化失败", exception);
        }
    }
}
