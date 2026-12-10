package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.editable.dto.EditEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.EditableDocResponse;
import cn.edu.zjut.backend.editable.dto.EditableVersionResponse;
import cn.edu.zjut.backend.editable.dto.GenerateEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.RerunEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.RollbackEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.SaveEditableDocRequest;
import cn.edu.zjut.backend.editable.entity.EditableDoc;
import cn.edu.zjut.backend.editable.entity.EditableDocVersion;
import cn.edu.zjut.backend.editable.mapper.EditableDocMapper;
import cn.edu.zjut.backend.editable.mapper.EditableDocVersionMapper;
import cn.edu.zjut.backend.editable.model.CreatedEditableDoc;
import cn.edu.zjut.backend.editable.model.TiptapContent;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskLogWriter;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * EDIT_DOC 核心闭环：生成、AI 编辑、手动保存、版本、回滚、RERUN 和完成。
 */
@Service
@RequiredArgsConstructor
public class EditableDocService {

    private static final Set<String> GENERATABLE_STATUSES = Set.of("PENDING", "FAILED", "NEEDS_RERUN");
    private static final Set<String> ROLLBACK_STATUSES = Set.of("PROCESSING", "COMPLETED");

    private final EditableDocMapper docMapper;
    private final EditableDocVersionMapper versionMapper;
    private final TaskMapper taskMapper;
    private final EditablePersistenceService persistenceService;
    private final EditableAiService aiService;
    private final TiptapJsonValidator tiptapJsonValidator;
    private final CanonicalJsonSerializer canonicalJsonSerializer;
    private final EditableEvidenceService evidenceService;
    private final TaskLogWriter taskLogWriter;

    public EditableDocResponse generate(Long taskId, GenerateEditableDocRequest request) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        if (task.getResultEditableDocId() != null) {
            throw new BizException(409, "任务已经生成过活文档");
        }
        if (!GENERATABLE_STATUSES.contains(task.getStatus())) {
            throw new BizException(409, "任务当前状态不允许生成活文档: " + task.getStatus());
        }
        if (taskMapper.claimForEditable(taskId, user.deptId()) == 0) {
            throw new BizException(409, "任务状态已变化，请刷新后重试");
        }
        logStatus(taskId, user.userId(), task.getStatus(), "PROCESSING", "EDIT_GENERATE");

        String title = normalizeTitle(request.title(), task.getTaskName());
        TiptapContent content;
        try {
            content = aiService.generate(taskId, user.deptId(), title, request.command());
        } catch (RuntimeException exception) {
            finishFailed(taskId, user, exception);
            throw exception;
        }

        String contentJson = serializeEnvelope(content.content());
        CreatedEditableDoc created;
        try {
            created = persistenceService.create(taskId, user.deptId(), user.userId(), title, contentJson);
        } catch (RuntimeException exception) {
            finishFailed(taskId, user, exception);
            throw exception;
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("editableDocId", created.doc().getId());
        detail.put("versionId", created.version().getId());
        detail.put("operationType", created.version().getOperationType());
        taskLogWriter.write(taskId, user.userId(), "EDIT_GENERATE", detail);
        return toResponse(created.doc(), created.version());
    }

    public EditableDocResponse get(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForRead(taskId, user);
        EditableDoc doc = requireDoc(task);
        EditableDocVersion current = requireCurrent(doc);
        return toResponse(doc, current);
    }

    public List<EditableVersionResponse> listVersions(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForRead(taskId, user);
        EditableDoc doc = requireDoc(task);
        return versionMapper.selectByDoc(doc.getId()).stream()
                .map(version -> new EditableVersionResponse(
                        version.getId(),
                        version.getVersionNo(),
                        version.getOperationType(),
                        version.getCreatedBy(),
                        version.getCreatedAt(),
                        parseContent(version)))
                .toList();
    }

    public EditableDocResponse edit(Long taskId, EditEditableDocRequest request) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        requireProcessing(task);
        EditableDoc doc = requireDoc(task);
        EditableDocVersion current = requireCurrent(doc);
        requireBaseVersion(current, request.baseVersionId());

        TiptapContent content = aiService.edit(
                taskId, user.deptId(), doc.getTitle(), request.baseVersionId(),
                contentObject(current), request.command());
        String contentJson = serializeEnvelope(content.content());
        EditableDocVersion version = persistenceService.append(
                doc.getId(), request.baseVersionId(), user.userId(), contentJson, "AI_EDIT");
        logVersion(taskId, user.userId(), "EDIT_AI_EDIT", version);
        return toResponse(doc, version);
    }

    public EditableDocResponse saveManual(Long taskId, SaveEditableDocRequest request) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        requireProcessing(task);
        EditableDoc doc = requireDoc(task);
        EditableDocVersion current = requireCurrent(doc);
        requireBaseVersion(current, request.baseVersionId());

        TiptapContent content = tiptapJsonValidator.validateAndPrepare(request.content());
        evidenceService.validateAuthorized(taskId, user.deptId(), content.evidenceRefs());
        String contentJson = serializeEnvelope(content.content());
        EditableDocVersion version = persistenceService.append(
                doc.getId(), request.baseVersionId(), user.userId(), contentJson, "MANUAL_EDIT");
        logVersion(taskId, user.userId(), "EDIT_MANUAL_SAVE", version);
        return toResponse(doc, version);
    }

    public EditableDocResponse rollback(Long taskId, RollbackEditableDocRequest request) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        if (!ROLLBACK_STATUSES.contains(task.getStatus())) {
            throw new BizException(409, "任务当前状态不允许回滚: " + task.getStatus());
        }
        EditableDoc doc = requireDoc(task);
        EditableDocVersion target = persistenceService.rollback(doc.getId(), request.targetVersionId());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("targetVersionId", target.getId());
        detail.put("targetVersionNo", target.getVersionNo());
        taskLogWriter.write(taskId, user.userId(), "EDIT_ROLLBACK", detail);
        return toResponse(doc, target);
    }

    public EditableDocResponse rerun(Long taskId, RerunEditableDocRequest request) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        if (!"NEEDS_RERUN".equals(task.getStatus()) && !"PROCESSING".equals(task.getStatus())) {
            throw new BizException(409, "任务当前状态不允许 RERUN: " + task.getStatus());
        }
        EditableDoc doc = requireDoc(task);
        EditableDocVersion current = requireCurrent(doc);
        requireBaseVersion(current, request.baseVersionId());

        boolean claimed = false;
        if ("NEEDS_RERUN".equals(task.getStatus())) {
            if (taskMapper.claimForEditable(taskId, user.deptId()) == 0) {
                throw new BizException(409, "任务状态已变化，请刷新后重试");
            }
            claimed = true;
            logStatus(taskId, user.userId(), "NEEDS_RERUN", "PROCESSING", "EDIT_RERUN");
        }
        try {
            TiptapContent content = aiService.rerun(
                    taskId, user.deptId(), request.baseVersionId(), contentObject(current));
            String contentJson = serializeEnvelope(content.content());
            EditableDocVersion version = persistenceService.append(
                    doc.getId(), request.baseVersionId(), user.userId(), contentJson, "AI_EDIT");
            logVersion(taskId, user.userId(), "EDIT_RERUN", version);
            return toResponse(doc, version);
        } catch (RuntimeException exception) {
            if (claimed) {
                taskMapper.finishEditable(taskId, user.deptId(), "NEEDS_RERUN", null);
                logStatus(taskId, user.userId(), "PROCESSING", "NEEDS_RERUN", "EDIT_RERUN_FAILED");
            }
            throw exception;
        }
    }

    public EditableDocResponse complete(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        Task task = requireTaskForWrite(taskId, user);
        requireProcessing(task);
        EditableDoc doc = requireDoc(task);
        EditableDocVersion current = requireCurrent(doc);
        if (taskMapper.finishEditable(taskId, user.deptId(), "COMPLETED", LocalDateTime.now()) == 0) {
            throw new BizException(409, "任务状态已变化，请刷新后重试");
        }
        docMapper.updateStatus(doc.getId(), "FINAL");
        doc.setStatus("FINAL");
        logStatus(taskId, user.userId(), "PROCESSING", "COMPLETED", "EDIT_COMPLETE");
        return toResponse(doc, current);
    }

    private Task requireTaskForWrite(Long taskId, UserContext user) {
        Task task = findTask(taskId, user.deptId());
        if (!"EDIT_DOC".equals(task.getTaskType())) {
            throw new BizException(400, "只有 EDIT_DOC 任务可以操作活文档");
        }
        boolean dispatcher = "ADMIN".equals(user.role()) || "DISPATCHER".equals(user.role());
        boolean assignee = task.getAssigneeId() != null && task.getAssigneeId().equals(user.userId());
        if (!dispatcher && !assignee) {
            throw new BizException(403, "只有分配员或当前处理员可以操作活文档");
        }
        return task;
    }

    private Task requireTaskForRead(Long taskId, UserContext user) {
        return requireTaskForWrite(taskId, user);
    }

    private Task findTask(Long taskId, Long deptId) {
        if (taskId == null || taskId <= 0) {
            throw new BizException(400, "taskId 无效");
        }
        Task task = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getId, taskId)
                .eq(Task::getDeptId, deptId));
        if (task == null) {
            throw new BizException(404, "任务不存在或不属于当前部门");
        }
        return task;
    }

    private EditableDoc requireDoc(Task task) {
        if (task.getResultEditableDocId() == null) {
            throw new BizException(404, "任务尚未生成活文档");
        }
        EditableDoc doc = docMapper.selectOne(new LambdaQueryWrapper<EditableDoc>()
                .eq(EditableDoc::getId, task.getResultEditableDocId())
                .eq(EditableDoc::getDeptId, task.getDeptId())
                .isNull(EditableDoc::getDeletedAt));
        if (doc == null) {
            throw new BizException(404, "活文档不存在");
        }
        return doc;
    }

    private EditableDocVersion requireCurrent(EditableDoc doc) {
        EditableDocVersion current = versionMapper.selectCurrent(doc.getId());
        if (current == null) {
            throw new BizException(404, "活文档没有可用版本");
        }
        return current;
    }

    private static void requireProcessing(Task task) {
        if (!"PROCESSING".equals(task.getStatus())) {
            throw new BizException(409, "任务当前状态不允许编辑: " + task.getStatus());
        }
    }

    private static void requireBaseVersion(EditableDocVersion current, Long baseVersionId) {
        if (!current.getId().equals(baseVersionId)) {
            throw new BizException(409, "活文档版本已变化，请刷新后重试");
        }
    }

    private ObjectNode contentObject(EditableDocVersion version) {
        JsonNode envelope = canonicalJsonSerializer.parse(version.getContentJson());
        JsonNode content = canonicalJsonSerializer.unwrapContent(envelope);
        if (!content.isObject()) {
            throw new BizException(500, "活文档 content 数据损坏");
        }
        return (ObjectNode) content;
    }

    private JsonNode parseContent(EditableDocVersion version) {
        return contentObject(version);
    }

    private String serializeEnvelope(JsonNode content) {
        return canonicalJsonSerializer.serialize(canonicalJsonSerializer.wrapEnvelope(content));
    }

    private EditableDocResponse toResponse(EditableDoc doc, EditableDocVersion version) {
        return new EditableDocResponse(
                doc.getId(),
                doc.getSourceTaskId(),
                doc.getTitle(),
                doc.getStatus(),
                version.getId(),
                version.getVersionNo(),
                version.getOperationType(),
                parseContent(version),
                doc.getUpdatedAt());
    }

    private void logVersion(Long taskId, Long userId, String action, EditableDocVersion version) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("versionId", version.getId());
        detail.put("versionNo", version.getVersionNo());
        detail.put("operationType", version.getOperationType());
        taskLogWriter.write(taskId, userId, action, detail);
    }

    private void logStatus(Long taskId, Long userId, String from, String to, String trigger) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", from);
        detail.put("to", to);
        detail.put("trigger", trigger);
        taskLogWriter.write(taskId, userId, "STATUS_CHANGE", detail);
    }

    private void finishFailed(Long taskId, UserContext user, RuntimeException exception) {
        if (taskMapper.finishEditable(taskId, user.deptId(), "FAILED", LocalDateTime.now()) == 0) {
            return;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", "PROCESSING");
        detail.put("to", "FAILED");
        detail.put("trigger", "EDIT_GENERATE");
        detail.put("error", truncate(exception.getMessage()));
        taskLogWriter.write(taskId, user.userId(), "STATUS_CHANGE", detail);
    }

    private static String normalizeTitle(String title, String fallback) {
        String value = StringUtils.hasText(title) ? title.strip() : fallback;
        if (!StringUtils.hasText(value)) {
            value = "未命名活文档";
        }
        return value.length() > 255 ? value.substring(0, 255) : value;
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= 500) {
            return value;
        }
        return value.substring(0, 500);
    }
}
