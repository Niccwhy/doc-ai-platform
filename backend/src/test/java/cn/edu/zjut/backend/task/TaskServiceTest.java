package cn.edu.zjut.backend.task;

import cn.edu.zjut.backend.auth.entity.SysUser;
import cn.edu.zjut.backend.auth.mapper.SysUserMapper;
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
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.entity.TaskLog;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import cn.edu.zjut.backend.task.mapper.TaskLogMapper;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private TaskDocumentRelMapper taskDocumentRelMapper;
    @Mock
    private TaskLogMapper taskLogMapper;
    @Mock
    private DocumentMapper documentMapper;
    @Mock
    private DocumentVersionMapper documentVersionMapper;
    @Mock
    private ExtractSchemaMapper extractSchemaMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private TenantAccessChecker tenantAccessChecker;

    private TaskService taskService;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Task.class);
    }

    @BeforeEach
    void setUp() {
        taskService = new TaskService(taskMapper, taskDocumentRelMapper, taskLogMapper,
                documentMapper, documentVersionMapper, extractSchemaMapper, sysUserMapper,
                tenantAccessChecker, new ObjectMapper());
        UserContextHolder.set(new UserContext(1L, 3L, "dispatcher", "DISPATCHER"));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldCreateExtractFillTaskWithDocumentVersionRange() {
        ExtractSchema schema = schema(8L, 3L);
        Document document = document(10L, 3L, "合同.pdf", "SOURCE");
        DocumentVersion version = version(20L, 10L, 1);
        when(extractSchemaMapper.selectOne(any())).thenReturn(schema);
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(documentVersionMapper.selectOne(any())).thenReturn(version);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of());
        when(taskLogMapper.selectList(any())).thenReturn(List.of());
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of());
        doAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            task.setId(100L);
            return 1;
        }).when(taskMapper).insert(any(Task.class));

        TaskDetailResponse response = taskService.createTask(new CreateTaskRequest(
                "二季度合同抽取", "提取关键字段", "EXTRACT_FILL", 8L, null,
                List.of(new TaskDocumentRequest(10L, 20L)), null));

        assertThat(response.taskId()).isEqualTo(100L);
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.taskType()).isEqualTo("EXTRACT_FILL");
        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(taskCaptor.capture());
        assertThat(taskCaptor.getValue().getDeptId()).isEqualTo(3L);
        assertThat(taskCaptor.getValue().getCreatorId()).isEqualTo(1L);
        assertThat(taskCaptor.getValue().getSchemaId()).isEqualTo(8L);
        ArgumentCaptor<TaskDocumentRel> relCaptor = ArgumentCaptor.forClass(TaskDocumentRel.class);
        verify(taskDocumentRelMapper).insert(relCaptor.capture());
        assertThat(relCaptor.getValue().getTaskId()).isEqualTo(100L);
        assertThat(relCaptor.getValue().getDocumentVersionId()).isEqualTo(20L);
        verify(taskLogMapper).insertLog(any(TaskLog.class));
    }

    @Test
    void shouldRejectExtractFillTaskWithoutSchema() {
        BizException exception = catchThrowableOfType(() -> taskService.createTask(new CreateTaskRequest(
                "缺少 Schema", null, "EXTRACT_FILL", null, null,
                List.of(new TaskDocumentRequest(10L, 20L)), null)), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(400);
        verify(taskMapper, never()).insert(any(Task.class));
    }

    @Test
    void shouldRejectDocumentOutsideCurrentDepartment() {
        when(extractSchemaMapper.selectOne(any())).thenReturn(schema(8L, 3L));
        when(documentMapper.selectOne(any())).thenReturn(null);

        BizException exception = catchThrowableOfType(() -> taskService.createTask(new CreateTaskRequest(
                "越权文件", null, "EXTRACT_FILL", 8L, null,
                List.of(new TaskDocumentRequest(99L, 999L)), null)), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(404);
        verify(taskMapper, never()).insert(any(Task.class));
    }

    @Test
    void shouldForceProcessorListQueryToCurrentAssignee() {
        UserContextHolder.set(new UserContext(9L, 3L, "processor", "PROCESSOR"));
        Page<Task> emptyPage = new Page<>(1, 10);
        emptyPage.setRecords(List.of());
        when(taskMapper.selectPage(any(), any())).thenReturn(emptyPage);

        taskService.listTasks(null, null, 77L, null, 1, 10);

        ArgumentCaptor<LambdaQueryWrapper<Task>> wrapperCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(taskMapper).selectPage(any(), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment()).contains("assignee_id");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values()).contains(9L);
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values()).doesNotContain(77L);
    }

    @Test
    void shouldAssignTaskToProcessorInSameDepartment() {
        Task task = task(100L, 3L, "PENDING", null);
        SysUser processor = processor(5L, 3L);
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(sysUserMapper.selectOne(any())).thenReturn(processor);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of());
        when(taskLogMapper.selectList(any())).thenReturn(List.of());
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of());

        TaskDetailResponse response = taskService.assignTask(100L, 5L);

        assertThat(response.assigneeId()).isEqualTo(5L);
        verify(taskMapper).update(isNull(), any());
        ArgumentCaptor<TaskLog> logCaptor = ArgumentCaptor.forClass(TaskLog.class);
        verify(taskLogMapper).insertLog(logCaptor.capture());
        assertThat(logCaptor.getValue().getAction()).isEqualTo("ASSIGN");
    }

    @Test
    void shouldRejectAssigningTaskToUserOutsideDepartment() {
        Task task = task(100L, 3L, "PENDING", null);
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        BizException exception = catchThrowableOfType(
                () -> taskService.assignTask(100L, 66L), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(404);
        verify(taskMapper, never()).update(any(), any());
    }

    @Test
    void shouldAutoAssignLeastLoadedProcessor() {
        Task task = task(100L, 3L, "PENDING", null);
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(taskMapper.selectProcessorWorkload(3L)).thenReturn(List.of(
                workload(5L, 4L), workload(6L, 1L)));
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of());
        when(taskLogMapper.selectList(any())).thenReturn(List.of());
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of());

        TaskDetailResponse response = taskService.autoAssignTask(100L);

        assertThat(response.assigneeId()).isEqualTo(6L);
        ArgumentCaptor<TaskLog> logCaptor = ArgumentCaptor.forClass(TaskLog.class);
        verify(taskLogMapper).insertLog(logCaptor.capture());
        assertThat(logCaptor.getValue().getAction()).isEqualTo("AUTO_ASSIGN");
        assertThat(logCaptor.getValue().getDetail()).contains("\"assigneeId\":6");
    }

    @Test
    void shouldSkipAssignmentByClearingAssignee() {
        Task task = task(100L, 3L, "PENDING", 5L);
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of());
        when(taskLogMapper.selectList(any())).thenReturn(List.of());
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of());

        TaskDetailResponse response = taskService.skipAssignment(100L);

        assertThat(response.assigneeId()).isNull();
        verify(taskMapper).update(isNull(), any());
        ArgumentCaptor<TaskLog> logCaptor = ArgumentCaptor.forClass(TaskLog.class);
        verify(taskLogMapper).insertLog(logCaptor.capture());
        assertThat(logCaptor.getValue().getAction()).isEqualTo("SKIP_ASSIGNMENT");
    }

    @Test
    void shouldStartAssignedTaskAndClearCompletedAt() {
        Task task = task(100L, 3L, "PENDING", 5L);
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of());
        when(taskLogMapper.selectList(any())).thenReturn(List.of());
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of());

        TaskDetailResponse response = taskService.updateStatus(100L, "PROCESSING");

        assertThat(response.status()).isEqualTo("PROCESSING");
        verify(taskMapper).update(isNull(), any());
        ArgumentCaptor<TaskLog> logCaptor = ArgumentCaptor.forClass(TaskLog.class);
        verify(taskLogMapper).insertLog(logCaptor.capture());
        assertThat(logCaptor.getValue().getAction()).isEqualTo("STATUS_CHANGE");
    }

    @Test
    void shouldRejectInvalidStatusTransition() {
        Task task = task(100L, 3L, "PENDING", 5L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        BizException exception = catchThrowableOfType(
                () -> taskService.updateStatus(100L, "COMPLETED"), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(409);
        verify(taskMapper, never()).update(any(), any());
    }

    @Test
    void shouldRejectProcessorAccessingTaskAssignedToAnotherUser() {
        UserContextHolder.set(new UserContext(9L, 3L, "processor", "PROCESSOR"));
        Task task = task(100L, 3L, "PENDING", 5L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        BizException exception = catchThrowableOfType(
                () -> taskService.updateStatus(100L, "PROCESSING"), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(403);
    }

    @Test
    void shouldRejectStartingUnassignedTask() {
        Task task = task(100L, 3L, "PENDING", null);
        when(taskMapper.selectOne(any())).thenReturn(task);

        BizException exception = catchThrowableOfType(
                () -> taskService.updateStatus(100L, "PROCESSING"), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(409);
    }

    private static Task task(Long id, Long deptId, String status, Long assigneeId) {
        Task task = new Task();
        task.setId(id);
        task.setDeptId(deptId);
        task.setCreatorId(1L);
        task.setAssigneeId(assigneeId);
        task.setTaskName("测试任务");
        task.setTaskType("EXTRACT_FILL");
        task.setStatus(status);
        return task;
    }

    private static ExtractSchema schema(Long id, Long deptId) {
        ExtractSchema schema = new ExtractSchema();
        schema.setId(id);
        schema.setDeptId(deptId);
        schema.setName("合同字段");
        return schema;
    }

    private static Document document(Long id, Long deptId, String fileName, String category) {
        Document document = new Document();
        document.setId(id);
        document.setDeptId(deptId);
        document.setFileName(fileName);
        document.setFileCategory(category);
        return document;
    }

    private static DocumentVersion version(Long id, Long documentId, int versionNo) {
        DocumentVersion version = new DocumentVersion();
        version.setId(id);
        version.setDocumentId(documentId);
        version.setVersionNo(versionNo);
        version.setParseStatus("PARSED");
        return version;
    }

    private static SysUser processor(Long id, Long deptId) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setDeptId(deptId);
        user.setRealName("处理员" + id);
        user.setRole("PROCESSOR");
        user.setStatus(1);
        return user;
    }

    private static ProcessorWorkload workload(Long userId, long activeCount) {
        ProcessorWorkload workload = new ProcessorWorkload();
        workload.setUserId(userId);
        workload.setUsername("user" + userId);
        workload.setRealName("处理员" + userId);
        workload.setActiveTaskCount(activeCount);
        workload.setTotalTaskCount(activeCount);
        return workload;
    }
}
