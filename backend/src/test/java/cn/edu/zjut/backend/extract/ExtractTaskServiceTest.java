package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.ExecuteTaskResponse;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.extract.service.ExtractExecutionService;
import cn.edu.zjut.backend.extract.service.ExtractTaskService;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskLogWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExtractTaskServiceTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private TaskDocumentRelMapper taskDocumentRelMapper;
    @Mock
    private DocumentVersionMapper documentVersionMapper;
    @Mock
    private ExtractSchemaMapper schemaMapper;
    @Mock
    private TenantAccessChecker tenantAccessChecker;
    @Mock
    private TaskLogWriter taskLogWriter;
    @Mock
    private ExtractExecutionService executionService;

    private ExtractTaskService service;
    private Task task;
    private ExtractSchema schema;
    private TaskDocumentRel relation;
    private DocumentVersion version;

    @BeforeEach
    void setUp() {
        service = new ExtractTaskService(taskMapper, taskDocumentRelMapper, documentVersionMapper,
                schemaMapper, tenantAccessChecker, taskLogWriter, executionService);
        UserContextHolder.set(new UserContext(5L, 3L, "processor", "PROCESSOR"));

        task = new Task();
        task.setId(12L);
        task.setDeptId(3L);
        task.setAssigneeId(5L);
        task.setTaskType("EXTRACT_FILL");
        task.setStatus("PENDING");
        task.setSchemaId(8L);

        schema = new ExtractSchema();
        schema.setId(8L);
        schema.setDeptId(3L);
        schema.setSchemaJson("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}}}");

        relation = new TaskDocumentRel();
        relation.setTaskId(12L);
        relation.setDocumentId(10L);
        relation.setDocumentVersionId(20L);

        version = new DocumentVersion();
        version.setId(20L);
        version.setDocumentId(10L);
        version.setParseStatus("PARSED");
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldClaimTaskAndSubmitAsyncExecution() {
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(schemaMapper.selectById(8L)).thenReturn(schema);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of(relation));
        when(documentVersionMapper.selectById(20L)).thenReturn(version);
        when(taskMapper.claimForExtraction(12L, 3L)).thenReturn(1);

        ExecuteTaskResponse response = service.start(12L);

        assertThat(response.taskId()).isEqualTo(12L);
        assertThat(response.status()).isEqualTo("PROCESSING");
        verify(taskMapper).claimForExtraction(12L, 3L);
        verify(taskLogWriter).write(eq(12L), eq(5L), eq("STATUS_CHANGE"), any());
        verify(executionService).executeAsync(12L, 5L);
    }

    @Test
    void shouldRejectProcessorWhoIsNotAssignee() {
        task.setAssigneeId(99L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        assertThatThrownBy(() -> service.start(12L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("分配员或当前处理员");
        verify(taskMapper, never()).claimForExtraction(any(), any());
        verifyNoInteractions(executionService);
    }

    @Test
    void shouldRejectUnparsedSourceVersion() {
        version.setParseStatus("UPLOADED");
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(schemaMapper.selectById(8L)).thenReturn(schema);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of(relation));
        when(documentVersionMapper.selectById(20L)).thenReturn(version);

        assertThatThrownBy(() -> service.start(12L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未解析完成");
        verify(taskMapper, never()).claimForExtraction(any(), any());
        verifyNoInteractions(executionService);
    }
}
