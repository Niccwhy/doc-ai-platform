package cn.edu.zjut.backend.editable;

import cn.edu.zjut.backend.editable.dto.EvidenceRefRow;
import cn.edu.zjut.backend.editable.mapper.EditableEvidenceMapper;
import cn.edu.zjut.backend.editable.model.EvidenceRef;
import cn.edu.zjut.backend.editable.model.StaleScanResult;
import cn.edu.zjut.backend.editable.service.EditableEvidenceService;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EditableEvidenceServiceTest {

    @Mock
    private EditableEvidenceMapper evidenceMapper;
    @Mock
    private TaskDocumentRelMapper taskDocumentRelMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private EditableEvidenceService service;

    @BeforeEach
    void setUp() {
        service = new EditableEvidenceService(evidenceMapper, taskDocumentRelMapper);
    }

    @Test
    void shouldMarkStaleRefAndBuildEvidencePath() throws Exception {
        TaskDocumentRel relation = new TaskDocumentRel();
        relation.setTaskId(1L);
        relation.setDocumentId(10L);
        relation.setDocumentVersionId(21L);
        when(taskDocumentRelMapper.selectList(any())).thenReturn(List.of(relation));

        ObjectNode content = (ObjectNode) objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {"type":"paragraph","content":[
                      {"type":"text","text":"合同编号","marks":[
                        {"type":"evidence","attrs":{"refs":[
                          {"documentId":10,"documentVersionId":20,"blockId":17}
                        ]}}
                      ]}
                    ]}
                  ]
                }
                """);

        StaleScanResult result = service.scanStale(1L, content);

        assertThat(result.staleRefs()).hasSize(1);
        assertThat(result.staleRefs().getFirst().evidencePath())
                .isEqualTo("/content/0/content/0/marks/0/attrs/refs/0");
        assertThat(result.workContent().at(
                "/content/0/content/0/marks/0/attrs/refs/0/isStale").asBoolean()).isTrue();
        assertThat(content.at("/content/0/content/0/marks/0/attrs/refs/0/isStale").isMissingNode())
                .isTrue();
    }

    @Test
    void shouldValidateAuthorizedEvidence() {
        EvidenceRefRow row = new EvidenceRefRow();
        row.setDocumentId(10L);
        row.setDocumentVersionId(20L);
        row.setBlockId(17L);
        when(evidenceMapper.selectAuthorizedRefs(1L, 3L, List.of(17L))).thenReturn(List.of(row));

        service.validateAuthorized(1L, 3L, List.of(new EvidenceRef(10L, 20L, 17L)));
    }

    @Test
    void shouldRejectUnauthorizedEvidence() {
        when(evidenceMapper.selectAuthorizedRefs(1L, 3L, List.of(99L))).thenReturn(List.of());

        assertThatThrownBy(() -> service.validateAuthorized(
                1L, 3L, List.of(new EvidenceRef(10L, 20L, 99L))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("授权范围");
    }
}
