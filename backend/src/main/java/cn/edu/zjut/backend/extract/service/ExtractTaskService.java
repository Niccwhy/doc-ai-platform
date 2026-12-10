package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.ExecuteTaskResponse;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskLogWriter;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * EXTRACT_FILL 执行入口：同步校验并领取任务，提交成功后交给异步线程执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractTaskService {

    private static final Set<String> EXECUTABLE_STATUSES = Set.of("PENDING", "FAILED", "NEEDS_RERUN");

    private final TaskMapper taskMapper;
    private final TaskDocumentRelMapper taskDocumentRelMapper;
    private final DocumentVersionMapper documentVersionMapper;
    private final ExtractSchemaMapper schemaMapper;
    private final TenantAccessChecker tenantAccessChecker;
    private final TaskLogWriter taskLogWriter;
    private final ExtractExecutionService executionService;

    @Transactional
    public ExecuteTaskResponse start(Long taskId) {
        UserContext user = UserContextHolder.getRequired();
        tenantAccessChecker.requireSameDepartment(user.deptId());
        Task task = findTask(taskId, user.deptId());

        if (!"EXTRACT_FILL".equals(task.getTaskType())) {
            throw new BizException(400, "只有 EXTRACT_FILL 任务可以执行抽取");
        }
        if (task.getSchemaId() == null) {
            throw new BizException(400, "任务未关联 Schema");
        }
        boolean dispatcher = "ADMIN".equals(user.role()) || "DISPATCHER".equals(user.role());
        boolean assignee = task.getAssigneeId() != null && task.getAssigneeId().equals(user.userId());
        if (!dispatcher && !assignee) {
            throw new BizException(403, "只有分配员或当前处理员可以执行任务");
        }
        if (!EXECUTABLE_STATUSES.contains(task.getStatus())) {
            throw new BizException(409, "当前任务状态不允许执行: " + task.getStatus());
        }

        ExtractSchema schema = schemaMapper.selectById(task.getSchemaId());
        if (schema == null || !task.getDeptId().equals(schema.getDeptId())) {
            throw new BizException(404, "任务关联的 Schema 不存在或不属于当前部门");
        }
        validateSourceVersions(taskId);

        int claimed = taskMapper.claimForExtraction(taskId, user.deptId());
        if (claimed == 0) {
            throw new BizException(409, "任务状态已变化，请刷新后重试");
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("from", task.getStatus());
        detail.put("to", "PROCESSING");
        detail.put("trigger", "EXECUTE");
        taskLogWriter.write(taskId, user.userId(), "STATUS_CHANGE", detail);
        scheduleAfterCommit(taskId, user.userId());
        return new ExecuteTaskResponse(taskId, "PROCESSING");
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

    private void validateSourceVersions(Long taskId) {
        List<TaskDocumentRel> relations = taskDocumentRelMapper.selectList(
                new LambdaQueryWrapper<TaskDocumentRel>().eq(TaskDocumentRel::getTaskId, taskId));
        if (relations.isEmpty()) {
            throw new BizException(409, "任务没有关联任何文件版本");
        }
        for (TaskDocumentRel relation : relations) {
            DocumentVersion version = documentVersionMapper.selectById(relation.getDocumentVersionId());
            if (version == null || !"PARSED".equals(version.getParseStatus())) {
                throw new BizException(409,
                        "存在未解析完成的文件版本: " + relation.getDocumentVersionId()
                                + "，请等待解析完成后再执行");
            }
        }
    }

    private void scheduleAfterCommit(Long taskId, Long operatorId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            submit(taskId, operatorId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(taskId, operatorId);
            }
        });
    }

    private void submit(Long taskId, Long operatorId) {
        try {
            executionService.executeAsync(taskId, operatorId);
        } catch (RuntimeException exception) {
            log.error("提交 EXTRACT_FILL 异步任务失败，taskId={}", taskId, exception);
            try {
                executionService.failSubmission(taskId, operatorId, exception.getMessage());
            } catch (RuntimeException fallbackException) {
                log.error("标记 EXTRACT_FILL 任务失败状态也失败，taskId={}", taskId, fallbackException);
            }
        }
    }
}
