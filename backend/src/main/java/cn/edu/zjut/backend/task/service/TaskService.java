package cn.edu.zjut.backend.task.service;

import cn.edu.zjut.backend.auth.entity.SysUser;
import cn.edu.zjut.backend.auth.mapper.SysUserMapper;
import cn.edu.zjut.backend.common.PageResult;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.dto.CreateTaskRequest;
import cn.edu.zjut.backend.task.dto.ProcessorWorkload;
import cn.edu.zjut.backend.task.dto.TaskDetailResponse;
import cn.edu.zjut.backend.task.dto.TaskDocumentRequest;
import cn.edu.zjut.backend.task.dto.TaskDocumentResponse;
import cn.edu.zjut.backend.task.dto.TaskLogResponse;
import cn.edu.zjut.backend.task.dto.TaskSummaryResponse;
import cn.edu.zjut.backend.task.dto.WorkloadResponse;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.entity.TaskLog;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import cn.edu.zjut.backend.task.mapper.TaskLogMapper;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 任务创建、查询、分配与状态流转。
 * 任务及其文件范围均按部门隔离，状态只能通过本服务变更。
 */
@Service
@RequiredArgsConstructor
public class TaskService {

    private static final String TASK_TYPE_EXTRACT_FILL = "EXTRACT_FILL";
    private static final String TASK_TYPE_EDIT_DOC = "EDIT_DOC";
    private static final Set<String> TASK_TYPES = Set.of(TASK_TYPE_EXTRACT_FILL, TASK_TYPE_EDIT_DOC);
    private static final Set<String> TASK_STATUSES =
            Set.of("PENDING", "PROCESSING", "COMPLETED", "FAILED", "NEEDS_RERUN");
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "PENDING", Set.of("PROCESSING"),
            "PROCESSING", Set.of("COMPLETED", "FAILED"),
            "FAILED", Set.of("PROCESSING"),
            "NEEDS_RERUN", Set.of("PROCESSING"),
            "COMPLETED", Set.of());
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 100;

    private final TaskMapper taskMapper;
    private final TaskDocumentRelMapper taskDocumentRelMapper;
    private final TaskLogMapper taskLogMapper;
    private final DocumentMapper documentMapper;
    private final DocumentVersionMapper documentVersionMapper;
    private final ExtractSchemaMapper extractSchemaMapper;
    private final SysUserMapper sysUserMapper;
    private final TenantAccessChecker tenantAccessChecker;
    private final ObjectMapper objectMapper;

    @Transactional
    public TaskDetailResponse createTask(CreateTaskRequest request) {
        UserContext user = requireDispatcher();
        String taskType = normalizeTaskType(request.taskType());
        validateTypeOptions(taskType, request.schemaId(), request.templateDocId());
        String taskName = normalizeTaskName(request.taskName());
        String description = normalizeDescription(request.description());

        ExtractSchema schema = request.schemaId() == null
                ? null : findSchema(user.deptId(), request.schemaId());
        Document template = request.templateDocId() == null
                ? null : findTemplate(user.deptId(), request.templateDocId());
        SysUser assignee = request.assigneeId() == null
                ? null : findProcessor(user.deptId(), request.assigneeId());
        List<TaskDocumentRel> relations = resolveDocumentRelations(user.deptId(), request.documents());

        Task task = new Task();
        task.setDeptId(user.deptId());
        task.setCreatorId(user.userId());
        task.setAssigneeId(assignee == null ? null : assignee.getId());
        task.setTaskName(taskName);
        task.setDescription(description);
        task.setTaskType(taskType);
        task.setSchemaId(schema == null ? null : schema.getId());
        task.setTemplateDocId(template == null ? null : template.getId());
        task.setStatus("PENDING");
        taskMapper.insert(task);

        for (TaskDocumentRel relation : relations) {
            relation.setTaskId(task.getId());
            taskDocumentRelMapper.insert(relation);
        }

        Map<String, Object> createDetail = new LinkedHashMap<>();
        createDetail.put("taskType", taskType);
        createDetail.put("documentCount", relations.size());
        createDetail.put("assigneeId", task.getAssigneeId());
        writeLog(task.getId(), user.userId(), "CREATE", createDetail);
        if (assignee != null) {
            writeLog(task.getId(), user.userId(), "ASSIGN", assigneeDetail(assignee));
        }
        Task persisted = taskMapper.selectById(task.getId());
        return buildDetail(persisted == null ? task : persisted);
    }

    public PageResult<TaskSummaryResponse> listTasks(String status, String taskType, Long assigneeId,
                                                      String keyword, Integer pageNo, Integer pageSize) {
        UserContext user = UserContextHolder.getRequired();
        boolean processor = isProcessor(user);
        Long effectiveAssigneeId = processor ? user.userId() : assigneeId;
        String normalizedStatus = normalizeStatusFilter(status);
        String normalizedTaskType = normalizeTaskTypeFilter(taskType);
        String search = StringUtils.hasText(keyword) ? keyword.strip() : null;
        int normalizedPageNo = normalizePageNo(pageNo);
        int normalizedPageSize = normalizePageSize(pageSize);

        LambdaQueryWrapper<Task> query = new LambdaQueryWrapper<Task>()
                .eq(Task::getDeptId, user.deptId())
                .eq(normalizedStatus != null, Task::getStatus, normalizedStatus)
                .eq(normalizedTaskType != null, Task::getTaskType, normalizedTaskType)
                .eq(effectiveAssigneeId != null, Task::getAssigneeId, effectiveAssigneeId)
                .like(search != null, Task::getTaskName, search)
                .orderByDesc(Task::getCreatedAt)
                .orderByDesc(Task::getId);
        Page<Task> page = taskMapper.selectPage(
                new Page<>(normalizedPageNo, normalizedPageSize), query);

        List<TaskSummaryResponse> items = toTaskSummaries(page.getRecords());
        return PageResult.of(page.getTotal(), normalizedPageNo, normalizedPageSize, items);
    }

    public TaskDetailResponse getTaskDetail(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        return buildDetail(findTaskForView(user, taskId));
    }

    public List<TaskDocumentResponse> listTaskDocuments(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        Task task = findTaskForView(user, taskId);
        return toDocumentResponses(listRelations(task.getId()));
    }

    public List<WorkloadResponse> listProcessorWorkload() {
        UserContext user = requireDispatcher();
        return taskMapper.selectProcessorWorkload(user.deptId()).stream()
                .map(workload -> new WorkloadResponse(
                        workload.getUserId(),
                        workload.getUsername(),
                        workload.getRealName(),
                        workload.getActiveTaskCount(),
                        workload.getTotalTaskCount()))
                .toList();
    }

    @Transactional
    public TaskDetailResponse assignTask(Long taskId, Long assigneeId) {
        UserContext user = requireDispatcher();
        Task task = findTask(user.deptId(), taskId);
        ensureAssignable(task);
        SysUser assignee = findProcessor(user.deptId(), assigneeId);
        if (assignee.getId().equals(task.getAssigneeId())) {
            return buildDetail(task);
        }
        task.setAssigneeId(assignee.getId());
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getId, task.getId())
                .set(Task::getAssigneeId, assignee.getId()));
        writeLog(task.getId(), user.userId(), "ASSIGN", assigneeDetail(assignee));
        return buildDetail(task);
    }

    @Transactional
    public TaskDetailResponse autoAssignTask(Long taskId) {
        UserContext user = requireDispatcher();
        Task task = findTask(user.deptId(), taskId);
        ensureAssignable(task);
        List<ProcessorWorkload> workloads = taskMapper.selectProcessorWorkload(user.deptId());
        if (workloads.isEmpty()) {
            throw new BizException(409, "当前部门没有可分配的处理员");
        }
        ProcessorWorkload selected = workloads.stream()
                .min(Comparator.comparingLong(
                                (ProcessorWorkload workload) -> effectiveActiveCount(task, workload))
                        .thenComparingLong(ProcessorWorkload::getUserId))
                .orElseThrow(() -> new BizException(409, "当前部门没有可分配的处理员"));
        long selectedActiveCount = effectiveActiveCount(task, selected);
        task.setAssigneeId(selected.getUserId());
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getId, task.getId())
                .set(Task::getAssigneeId, selected.getUserId()));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("assigneeId", selected.getUserId());
        detail.put("assigneeName", selected.getRealName());
        detail.put("activeTaskCount", selectedActiveCount);
        writeLog(task.getId(), user.userId(), "AUTO_ASSIGN", detail);
        return buildDetail(task);
    }

    @Transactional
    public TaskDetailResponse skipAssignment(Long taskId) {
        UserContext user = requireDispatcher();
        Task task = findTask(user.deptId(), taskId);
        if (!Set.of("PENDING", "NEEDS_RERUN").contains(task.getStatus())) {
            throw new BizException(409, "任务已进入处理阶段，不能跳过分配");
        }
        if (task.getAssigneeId() == null) {
            return buildDetail(task);
        }
        Long previousAssigneeId = task.getAssigneeId();
        task.setAssigneeId(null);
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getId, task.getId())
                .set(Task::getAssigneeId, null));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("previousAssigneeId", previousAssigneeId);
        writeLog(task.getId(), user.userId(), "SKIP_ASSIGNMENT", detail);
        return buildDetail(task);
    }

    @Transactional
    public TaskDetailResponse updateStatus(Long taskId, String requestedStatus) {
        UserContext user = UserContextHolder.getRequired();
        Task task = findTaskForView(user, taskId);
        String targetStatus = normalizeStatus(requestedStatus);
        ensureTransitionAllowed(task.getStatus(), targetStatus);

        boolean dispatcher = isDispatcher(user);
        boolean assignee = task.getAssigneeId() != null && task.getAssigneeId().equals(user.userId());
        if (!dispatcher && !assignee) {
            throw new BizException(403, "仅任务分配员或当前处理员可以更新任务状态");
        }
        if ("PROCESSING".equals(targetStatus) && task.getAssigneeId() == null) {
            throw new BizException(409, "任务尚未分配，无法开始处理");
        }

        LocalDateTime completedAt = "COMPLETED".equals(targetStatus) || "FAILED".equals(targetStatus)
                ? LocalDateTime.now() : null;
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getId, task.getId())
                .set(Task::getStatus, targetStatus)
                .set(Task::getCompletedAt, completedAt));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", task.getStatus());
        detail.put("to", targetStatus);
        writeLog(task.getId(), user.userId(), "STATUS_CHANGE", detail);

        task.setStatus(targetStatus);
        task.setCompletedAt(completedAt);
        return buildDetail(task);
    }

    private TaskDetailResponse buildDetail(Task task) {
        List<TaskDocumentRel> relations = listRelations(task.getId());
        List<TaskDocumentResponse> documents = toDocumentResponses(relations);
        List<TaskLog> logs = taskLogMapper.selectList(new LambdaQueryWrapper<TaskLog>()
                .eq(TaskLog::getTaskId, task.getId())
                .orderByAsc(TaskLog::getCreatedAt)
                .orderByAsc(TaskLog::getId));
        Set<Long> userIds = logs.stream()
                .map(TaskLog::getOperatorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        userIds.add(task.getCreatorId());
        if (task.getAssigneeId() != null) {
            userIds.add(task.getAssigneeId());
        }
        Map<Long, SysUser> users = loadUsers(userIds);
        ExtractSchema schema = task.getSchemaId() == null
                ? null : extractSchemaMapper.selectById(task.getSchemaId());
        Document template = task.getTemplateDocId() == null
                ? null : documentMapper.selectById(task.getTemplateDocId());
        SysUser creator = users.get(task.getCreatorId());
        SysUser assignee = task.getAssigneeId() == null ? null : users.get(task.getAssigneeId());

        List<TaskLogResponse> logResponses = logs.stream()
                .map(log -> {
                    SysUser operator = log.getOperatorId() == null ? null : users.get(log.getOperatorId());
                    return new TaskLogResponse(
                            log.getId(),
                            log.getOperatorId(),
                            operator == null ? null : operator.getRealName(),
                            log.getAction(),
                            readJson(log.getDetail()),
                            log.getCreatedAt());
                })
                .toList();

        return new TaskDetailResponse(
                task.getId(),
                task.getTaskName(),
                task.getDescription(),
                task.getTaskType(),
                task.getStatus(),
                task.getCreatorId(),
                creator == null ? null : creator.getRealName(),
                task.getAssigneeId(),
                assignee == null ? null : assignee.getRealName(),
                task.getSchemaId(),
                schema == null ? null : schema.getName(),
                task.getTemplateDocId(),
                template == null ? null : template.getFileName(),
                documents,
                logResponses,
                task.getCreatedAt(),
                task.getCompletedAt());
    }

    private List<TaskSummaryResponse> toTaskSummaries(List<Task> tasks) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        List<Long> taskIds = tasks.stream().map(Task::getId).toList();
        Map<Long, Integer> documentCounts = new HashMap<>();
        for (TaskDocumentRel relation : taskDocumentRelMapper.selectList(
                new LambdaQueryWrapper<TaskDocumentRel>().in(TaskDocumentRel::getTaskId, taskIds))) {
            documentCounts.merge(relation.getTaskId(), 1, Integer::sum);
        }
        Set<Long> userIds = tasks.stream()
                .flatMap(task -> java.util.stream.Stream.of(task.getCreatorId(), task.getAssigneeId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        Map<Long, SysUser> users = loadUsers(userIds);
        Map<Long, ExtractSchema> schemas = loadSchemas(tasks);
        Map<Long, Document> templates = loadTemplates(tasks);

        return tasks.stream()
                .map(task -> {
                    SysUser creator = users.get(task.getCreatorId());
                    SysUser assignee = task.getAssigneeId() == null ? null : users.get(task.getAssigneeId());
                    ExtractSchema schema = task.getSchemaId() == null ? null : schemas.get(task.getSchemaId());
                    Document template = task.getTemplateDocId() == null ? null : templates.get(task.getTemplateDocId());
                    return new TaskSummaryResponse(
                            task.getId(),
                            task.getTaskName(),
                            task.getTaskType(),
                            task.getStatus(),
                            task.getCreatorId(),
                            creator == null ? null : creator.getRealName(),
                            task.getAssigneeId(),
                            assignee == null ? null : assignee.getRealName(),
                            task.getSchemaId(),
                            schema == null ? null : schema.getName(),
                            task.getTemplateDocId(),
                            template == null ? null : template.getFileName(),
                            documentCounts.getOrDefault(task.getId(), 0),
                            task.getCreatedAt(),
                            task.getCompletedAt());
                })
                .toList();
    }

    private List<TaskDocumentRel> resolveDocumentRelations(Long deptId, List<TaskDocumentRequest> documents) {
        if (documents == null || documents.isEmpty()) {
            throw new BizException(400, "任务必须至少关联一个文件版本");
        }
        Set<Long> documentIds = new HashSet<>();
        List<TaskDocumentRel> relations = new ArrayList<>();
        for (TaskDocumentRequest request : documents) {
            if (!documentIds.add(request.documentId())) {
                throw new BizException(400, "同一文件只能关联一个版本: " + request.documentId());
            }
            Document document = documentMapper.selectOne(new LambdaQueryWrapper<Document>()
                    .eq(Document::getId, request.documentId())
                    .eq(Document::getDeptId, deptId)
                    .isNull(Document::getDeletedAt));
            if (document == null) {
                throw new BizException(404, "文件不存在或不属于当前部门: " + request.documentId());
            }
            DocumentVersion version = documentVersionMapper.selectOne(new LambdaQueryWrapper<DocumentVersion>()
                    .eq(DocumentVersion::getId, request.documentVersionId())
                    .eq(DocumentVersion::getDocumentId, request.documentId()));
            if (version == null) {
                throw new BizException(404, "文件版本不存在或不属于该文件: " + request.documentVersionId());
            }
            TaskDocumentRel relation = new TaskDocumentRel();
            relation.setDocumentId(request.documentId());
            relation.setDocumentVersionId(request.documentVersionId());
            relations.add(relation);
        }
        return relations;
    }

    private List<TaskDocumentRel> listRelations(Long taskId) {
        return taskDocumentRelMapper.selectList(new LambdaQueryWrapper<TaskDocumentRel>()
                .eq(TaskDocumentRel::getTaskId, taskId)
                .orderByAsc(TaskDocumentRel::getDocumentId));
    }

    private List<TaskDocumentResponse> toDocumentResponses(List<TaskDocumentRel> relations) {
        if (relations.isEmpty()) {
            return List.of();
        }
        Set<Long> documentIds = relations.stream()
                .map(TaskDocumentRel::getDocumentId)
                .collect(Collectors.toSet());
        Set<Long> versionIds = relations.stream()
                .map(TaskDocumentRel::getDocumentVersionId)
                .collect(Collectors.toSet());
        Map<Long, Document> documents = documentMapper.selectBatchIds(documentIds).stream()
                .collect(Collectors.toMap(Document::getId, Function.identity(), (left, right) -> left));
        Map<Long, DocumentVersion> versions = documentVersionMapper.selectBatchIds(versionIds).stream()
                .collect(Collectors.toMap(DocumentVersion::getId, Function.identity(), (left, right) -> left));
        return relations.stream()
                .map(relation -> {
                    Document document = documents.get(relation.getDocumentId());
                    DocumentVersion version = versions.get(relation.getDocumentVersionId());
                    return new TaskDocumentResponse(
                            relation.getDocumentId(),
                            document == null ? null : document.getFileName(),
                            document == null ? null : document.getFileCategory(),
                            relation.getDocumentVersionId(),
                            version == null ? null : version.getVersionNo(),
                            version == null ? null : version.getParseStatus());
                })
                .toList();
    }

    private Map<Long, ExtractSchema> loadSchemas(List<Task> tasks) {
        Set<Long> schemaIds = tasks.stream()
                .map(Task::getSchemaId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (schemaIds.isEmpty()) {
            return Map.of();
        }
        return extractSchemaMapper.selectBatchIds(schemaIds).stream()
                .collect(Collectors.toMap(ExtractSchema::getId, Function.identity(), (left, right) -> left));
    }

    private Map<Long, Document> loadTemplates(List<Task> tasks) {
        Set<Long> templateIds = tasks.stream()
                .map(Task::getTemplateDocId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (templateIds.isEmpty()) {
            return Map.of();
        }
        return documentMapper.selectBatchIds(templateIds).stream()
                .collect(Collectors.toMap(Document::getId, Function.identity(), (left, right) -> left));
    }

    private Map<Long, SysUser> loadUsers(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (left, right) -> left));
    }

    private UserContext requireDispatcher() {
        UserContext user = UserContextHolder.getRequired();
        tenantAccessChecker.requireAnyRole("ADMIN", "DISPATCHER");
        tenantAccessChecker.requireSameDepartment(user.deptId());
        return user;
    }

    private Task findTaskForView(UserContext user, Long taskId) {
        Task task = findTask(user.deptId(), taskId);
        if (isProcessor(user) && !user.userId().equals(task.getAssigneeId())) {
            throw new BizException(403, "无权访问该任务");
        }
        return task;
    }

    private Task findTask(Long deptId, Long taskId) {
        if (taskId == null) {
            throw new BizException(400, "taskId 不能为空");
        }
        Task task = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getId, taskId)
                .eq(Task::getDeptId, deptId));
        if (task == null) {
            throw new BizException(404, "任务不存在或不属于当前部门");
        }
        return task;
    }

    private ExtractSchema findSchema(Long deptId, Long schemaId) {
        ExtractSchema schema = extractSchemaMapper.selectOne(new LambdaQueryWrapper<ExtractSchema>()
                .eq(ExtractSchema::getId, schemaId)
                .eq(ExtractSchema::getDeptId, deptId));
        if (schema == null) {
            throw new BizException(404, "Schema 不存在或不属于当前部门");
        }
        return schema;
    }

    private Document findTemplate(Long deptId, Long templateDocId) {
        Document template = documentMapper.selectOne(new LambdaQueryWrapper<Document>()
                .eq(Document::getId, templateDocId)
                .eq(Document::getDeptId, deptId)
                .isNull(Document::getDeletedAt));
        if (template == null) {
            throw new BizException(404, "模板文件不存在或不属于当前部门");
        }
        if (!"TEMPLATE".equals(template.getFileCategory())) {
            throw new BizException(400, "指定文件不是模板文件");
        }
        return template;
    }

    private SysUser findProcessor(Long deptId, Long userId) {
        SysUser user = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .eq(SysUser::getDeptId, deptId)
                .isNull(SysUser::getDeletedAt));
        if (user == null) {
            throw new BizException(404, "处理员不存在或不属于当前部门");
        }
        if (!"PROCESSOR".equals(user.getRole())) {
            throw new BizException(400, "任务只能分配给处理员");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BizException(400, "处理员账号已被禁用");
        }
        return user;
    }

    private static void ensureAssignable(Task task) {
        if ("COMPLETED".equals(task.getStatus())) {
            throw new BizException(409, "已完成的任务不能重新分配");
        }
    }

    private static void ensureTransitionAllowed(String currentStatus, String targetStatus) {
        Set<String> allowed = ALLOWED_TRANSITIONS.getOrDefault(currentStatus, Set.of());
        if (!allowed.contains(targetStatus)) {
            throw new BizException(409, "不允许的任务状态流转: " + currentStatus + " -> " + targetStatus);
        }
    }

    private static long effectiveActiveCount(Task task, ProcessorWorkload workload) {
        long count = workload.getActiveTaskCount();
        boolean currentAssignee = task.getAssigneeId() != null
                && task.getAssigneeId().equals(workload.getUserId());
        boolean activeStatus = "PENDING".equals(task.getStatus()) || "PROCESSING".equals(task.getStatus());
        return currentAssignee && activeStatus ? Math.max(count - 1, 0) : count;
    }

    private static Map<String, Object> assigneeDetail(SysUser assignee) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("assigneeId", assignee.getId());
        detail.put("assigneeName", assignee.getRealName());
        return detail;
    }

    private void writeLog(Long taskId, Long operatorId, String action, Map<String, Object> detail) {
        TaskLog taskLog = new TaskLog();
        taskLog.setTaskId(taskId);
        taskLog.setOperatorId(operatorId);
        taskLog.setAction(action);
        if (detail != null && !detail.isEmpty()) {
            try {
                taskLog.setDetail(objectMapper.writeValueAsString(detail));
            } catch (JsonProcessingException exception) {
                throw new BizException(500, "任务日志序列化失败", exception);
            }
        }
        taskLogMapper.insertLog(taskLog);
    }

    private JsonNode readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private static boolean isProcessor(UserContext user) {
        return "PROCESSOR".equals(user.role());
    }

    private static boolean isDispatcher(UserContext user) {
        return "ADMIN".equals(user.role()) || "DISPATCHER".equals(user.role());
    }

    private static void validateTypeOptions(String taskType, Long schemaId, Long templateDocId) {
        if (TASK_TYPE_EXTRACT_FILL.equals(taskType) && schemaId == null) {
            throw new BizException(400, "EXTRACT_FILL 任务必须选择 Schema");
        }
        if (TASK_TYPE_EDIT_DOC.equals(taskType) && schemaId != null) {
            throw new BizException(400, "EDIT_DOC 任务不使用 Schema");
        }
        if (TASK_TYPE_EDIT_DOC.equals(taskType) && templateDocId != null) {
            throw new BizException(400, "EDIT_DOC 任务不使用模板");
        }
    }

    private static String normalizeTaskType(String taskType) {
        if (!StringUtils.hasText(taskType)) {
            throw new BizException(400, "任务类型不能为空");
        }
        String normalized = taskType.trim().toUpperCase(Locale.ROOT);
        if (!TASK_TYPES.contains(normalized)) {
            throw new BizException(400, "不支持的任务类型: " + taskType);
        }
        return normalized;
    }

    private static String normalizeTaskTypeFilter(String taskType) {
        if (!StringUtils.hasText(taskType)) {
            return null;
        }
        String normalized = taskType.trim().toUpperCase(Locale.ROOT);
        if (!TASK_TYPES.contains(normalized)) {
            throw new BizException(400, "不支持的任务类型: " + taskType);
        }
        return normalized;
    }

    private static String normalizeStatus(String status) {
        if (!StringUtils.hasText(status)) {
            throw new BizException(400, "status 不能为空");
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!TASK_STATUSES.contains(normalized)) {
            throw new BizException(400, "不支持的任务状态: " + status);
        }
        return normalized;
    }

    private static String normalizeStatusFilter(String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!TASK_STATUSES.contains(normalized)) {
            throw new BizException(400, "不支持的任务状态: " + status);
        }
        return normalized;
    }

    private static String normalizeTaskName(String taskName) {
        if (!StringUtils.hasText(taskName)) {
            throw new BizException(400, "任务名称不能为空");
        }
        String normalized = taskName.strip();
        if (normalized.length() > 255) {
            throw new BizException(400, "任务名称不能超过 255 个字符");
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        String normalized = description.strip();
        if (normalized.length() > 2000) {
            throw new BizException(400, "任务描述不能超过 2000 个字符");
        }
        return normalized;
    }

    private static int normalizePageNo(Integer pageNo) {
        if (pageNo == null) {
            return 1;
        }
        if (pageNo < 1) {
            throw new BizException(400, "pageNo 必须大于等于 1");
        }
        return pageNo;
    }

    private static int normalizePageSize(Integer pageSize) {
        if (pageSize == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(400, "pageSize 必须在 1 到 100 之间");
        }
        return pageSize;
    }
}
