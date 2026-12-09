package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.UpdateExtractResultRequest;
import cn.edu.zjut.backend.extract.entity.ExtractResult;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractResultMapper;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.extract.service.ExtractResultService;
import cn.edu.zjut.backend.extract.service.SchemaValidator;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExtractResultServiceTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private ExtractResultMapper resultMapper;
    @Mock
    private ExtractSchemaMapper schemaMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ExtractResultService service;
    private Task task;
    private ExtractSchema schema;
    private ExtractResult result;

    @BeforeEach
    void setUp() {
        service = new ExtractResultService(taskMapper, resultMapper, schemaMapper,
                new SchemaValidator(objectMapper), objectMapper);
        UserContextHolder.set(new UserContext(5L, 3L, "processor", "PROCESSOR"));

        task = new Task();
        task.setId(12L);
        task.setDeptId(3L);
        task.setAssigneeId(5L);
        task.setStatus("COMPLETED");
        task.setSchemaId(8L);

        schema = new ExtractSchema();
        schema.setId(8L);
        schema.setDeptId(3L);
        schema.setSchemaJson("""
                {"type":"object","properties":{"contract_no":{"type":"string","title":"合同编号"}}}
                """);

        result = new ExtractResult();
        result.setId(100L);
        result.setTaskId(12L);
        result.setSchemaPath("/contract_no");
        result.setInstancePath("");
        result.setStatus("FOUND");
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldUpdateManualValueAndMarkModified() {
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(resultMapper.selectOne(any())).thenReturn(result);
        when(schemaMapper.selectById(8L)).thenReturn(schema);

        service.updateResult(12L, 100L,
                new UpdateExtractResultRequest(TextNode.valueOf("PO-2026-002")));

        verify(resultMapper).updateManualValue(12L, 100L, "\"PO-2026-002\"", "FOUND");
    }

    @Test
    void shouldRejectValueTypeMismatch() {
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(resultMapper.selectOne(any())).thenReturn(result);
        when(schemaMapper.selectById(8L)).thenReturn(schema);

        assertThatThrownBy(() -> service.updateResult(12L, 100L,
                new UpdateExtractResultRequest(IntNode.valueOf(1))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("类型");
        verify(resultMapper, never()).updateManualValue(any(), any(), any(), any());
    }

    @Test
    void shouldRejectProcessorWhoIsNotAssignee() {
        task.setAssigneeId(99L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        assertThatThrownBy(() -> service.updateResult(12L, 100L,
                new UpdateExtractResultRequest(TextNode.valueOf("x"))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("无权");
    }
}
