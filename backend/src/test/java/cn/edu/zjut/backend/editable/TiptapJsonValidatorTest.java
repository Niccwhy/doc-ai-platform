package cn.edu.zjut.backend.editable;

import cn.edu.zjut.backend.editable.model.TiptapContent;
import cn.edu.zjut.backend.editable.service.TiptapJsonValidator;
import cn.edu.zjut.backend.exception.BizException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TiptapJsonValidatorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private TiptapJsonValidator validator;

    @BeforeEach
    void setUp() {
        validator = new TiptapJsonValidator(objectMapper);
    }

    @Test
    void shouldAssignIdsAndCollectEvidence() throws Exception {
        TiptapContent content = validator.validateAndPrepare(objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {
                      "type":"paragraph",
                      "content":[
                        {
                          "type":"text",
                          "text":"合同编号：PO-2026-001",
                          "marks":[
                            {"type":"bold"},
                            {"type":"evidence","attrs":{"refs":[
                              {"documentId":10,"documentVersionId":20,"blockId":17}
                            ]}}
                          ]
                        }
                      ]
                    },
                    {
                      "type":"heading",
                      "attrs":{"level":1},
                      "content":[{"type":"text","text":"采购合同"}]
                    }
                  ]
                }
                """));

        assertThat(content.evidenceRefs()).hasSize(1);
        assertThat(content.evidenceRefs().getFirst().blockId()).isEqualTo(17L);
        assertThat(content.content().at("/content/0/attrs/id").asText()).isNotBlank();
        assertThat(content.content().at("/content/1/attrs/id").asText()).isNotBlank();
    }

    @Test
    void shouldRejectUnknownNodeType() throws Exception {
        JsonNode content = objectMapper.readTree("""
                {"type":"doc","content":[{"type":"table","content":[]}]}
                """);

        assertThatThrownBy(() -> validator.validateAndPrepare(content))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不允许子节点类型");
    }

    @Test
    void shouldReplaceDuplicateIds() throws Exception {
        String id = UUID.randomUUID().toString();
        TiptapContent content = validator.validateAndPrepare(objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {"type":"paragraph","attrs":{"id":"%s"},"content":[]},
                    {"type":"paragraph","attrs":{"id":"%s"},"content":[]}
                  ]
                }
                """.formatted(id, id)));

        Set<String> ids = new HashSet<>();
        ids.add(content.content().at("/content/0/attrs/id").asText());
        ids.add(content.content().at("/content/1/attrs/id").asText());
        assertThat(ids).hasSize(2);
    }

    @Test
    void shouldRejectUnsafeLink() throws Exception {
        JsonNode content = objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {"type":"paragraph","content":[
                      {"type":"text","text":"点我","marks":[
                        {"type":"link","attrs":{"href":"javascript:alert(1)"}}
                      ]}
                    ]}
                  ]
                }
                """);

        assertThatThrownBy(() -> validator.validateAndPrepare(content))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("href");
    }

    @Test
    void shouldRejectMarksOnBlockNode() throws Exception {
        JsonNode content = objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {"type":"paragraph","marks":[{"type":"bold"}],"content":[]}
                  ]
                }
                """);

        assertThatThrownBy(() -> validator.validateAndPrepare(content))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("marks");
    }

    @Test
    void shouldRejectInvalidEvidenceRef() throws Exception {
        JsonNode content = objectMapper.readTree("""
                {
                  "type":"doc",
                  "content":[
                    {"type":"paragraph","content":[
                      {"type":"text","text":"证据","marks":[
                        {"type":"evidence","attrs":{"refs":[{"documentId":10,"documentVersionId":20}]}}
                      ]}
                    ]}
                  ]
                }
                """);

        assertThatThrownBy(() -> validator.validateAndPrepare(content))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("blockId");
    }
}
