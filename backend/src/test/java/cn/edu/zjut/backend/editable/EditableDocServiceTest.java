package cn.edu.zjut.backend.editable;

import cn.edu.zjut.backend.editable.dto.EditableDocResponse;
import cn.edu.zjut.backend.editable.dto.GenerateEditableDocRequest;
import cn.edu.zjut.backend.editable.entity.EditableDoc;
import cn.edu.zjut.backend.editable.entity.EditableDocVersion;
import cn.edu.zjut.backend.editable.mapper.EditableDocMapper;
import cn.edu.zjut.backend.editable.mapper.EditableDocVersionMapper;
import cn.edu.zjut.backend.editable.model.CreatedEditableDoc;
import cn.edu.zjut.backend.editable.model.TiptapContent;
import cn.edu.zjut.backend.editable.service.CanonicalJsonSerializer;
import cn.edu.zjut.backend.editable.service.EditableAiService;
import cn.edu.zjut.backend.editable.service.EditableDocService;
import cn.edu.zjut.backend.editable.service.EditableEvidenceService;
import cn.edu.zjut.backend.editable.service.EditablePersistenceService;
import cn.edu.zjut.backend.editable.service.TiptapJsonValidator;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import cn.edu.zjut.backend.task.service.TaskLogWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EditableDocServiceTest {

    @Mock
    private EditableDocMapper docMapper;
    @Mock
    private EditableDocVersionMapper versionMapper;
    @Mock
    private TaskMapper taskMapper;
    @Mock
    private EditablePersistenceService persistenceService;
    @Mock
    private EditableAiService aiService;
    @Mock
    private EditableEvidenceService evidenceService;
    @Mock
    private TaskLogWriter taskLogWriter;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CanonicalJsonSerializer canonical = new CanonicalJsonSerializer(objectMapper);
    private final TiptapJsonValidator validator = new TiptapJsonValidator(objectMapper);
    private EditableDocService service;
    private Task task;
    private ObjectNode content;

    @BeforeEach
    void setUp() {
        service = new EditableDocService(docMapper, versionMapper, taskMapper, persistenceService,
                aiService, validator, canonical, evidenceService, taskLogWriter);
        UserContextHolder.set(new UserContext(5L, 3L, "processor", "PROCESSOR"));

        task = new Task();
        task.setId(12L);
        task.setDeptId(3L);
        task.setAssigneeId(5L);
        task.setTaskType("EDIT_DOC");
        task.setStatus("PENDING");
        task.setTaskName("测试活文档");

        content = objectMapper.createObjectNode();
        content.put("type", "doc");
        ObjectNode paragraph = content.putArray("content").addObject();
        paragraph.put("type", "paragraph");
        paragraph.putArray("content").addObject().put("type", "text").put("text", "测试内容");
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldGenerateEditableDoc() {
        when(taskMapper.selectOne(any())).thenReturn(task);
        when(taskMapper.claimForEditable(12L, 3L)).thenReturn(1);
        when(aiService.generate(12L, 3L, "测试活文档", "生成"))
                .thenReturn(new TiptapContent(content, List.of(), 3));

        EditableDoc doc = new EditableDoc();
        doc.setId(100L);
        doc.setDeptId(3L);
        doc.setCreatorId(5L);
        doc.setTitle("测试活文档");
        doc.setSourceTaskId(12L);
        doc.setStatus("DRAFT");
        doc.setUpdatedAt(LocalDateTime.now());
        EditableDocVersion version = new EditableDocVersion();
        version.setId(200L);
        version.setEditableDocId(100L);
        version.setVersionNo(1);
        version.setOperationType("AI_GENERATE");
        version.setContentJson(canonical.serialize(canonical.wrapEnvelope(content)));
        when(persistenceService.create(eq(12L), eq(3L), eq(5L), eq("测试活文档"), anyString()))
                .thenReturn(new CreatedEditableDoc(doc, version));

        EditableDocResponse response = service.generate(
                12L, new GenerateEditableDocRequest(null, "生成"));

        assertThat(response.editableDocId()).isEqualTo(100L);
        assertThat(response.currentVersionId()).isEqualTo(200L);
        assertThat(response.content().get("type").asText()).isEqualTo("doc");
        verify(taskMapper).claimForEditable(12L, 3L);
        verify(taskLogWriter).write(eq(12L), eq(5L), eq("EDIT_GENERATE"), any());
    }

    @Test
    void shouldRejectProcessorWhoIsNotAssignee() {
        task.setAssigneeId(99L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        assertThatThrownBy(() -> service.generate(
                12L, new GenerateEditableDocRequest(null, "生成")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("分配员或当前处理员");
        verify(taskMapper, never()).claimForEditable(any(), any());
    }

    @Test
    void shouldCompleteTaskAndMarkDocFinal() {
        task.setStatus("PROCESSING");
        task.setResultEditableDocId(100L);
        when(taskMapper.selectOne(any())).thenReturn(task);

        EditableDoc doc = new EditableDoc();
        doc.setId(100L);
        doc.setDeptId(3L);
        doc.setSourceTaskId(12L);
        doc.setStatus("DRAFT");
        doc.setTitle("测试活文档");
        when(docMapper.selectOne(any())).thenReturn(doc);

        EditableDocVersion version = new EditableDocVersion();
        version.setId(200L);
        version.setEditableDocId(100L);
        version.setVersionNo(1);
        version.setOperationType("AI_GENERATE");
        version.setContentJson(canonical.serialize(canonical.wrapEnvelope(content)));
        when(versionMapper.selectCurrent(100L)).thenReturn(version);
        when(taskMapper.finishEditable(eq(12L), eq(3L), eq("COMPLETED"), any())).thenReturn(1);

        EditableDocResponse response = service.complete(12L);

        assertThat(response.status()).isEqualTo("FINAL");
        verify(taskMapper).finishEditable(eq(12L), eq(3L), eq("COMPLETED"), any());
        verify(docMapper).updateStatus(100L, "FINAL");
    }
}
