package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.EvidenceBlock;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.extract.model.ValidatedExtractResponse;
import cn.edu.zjut.backend.extract.model.ValidatedResult;
import cn.edu.zjut.backend.extract.service.ExtractResponseValidator;
import cn.edu.zjut.backend.extract.service.SchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtractResponseValidatorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SchemaValidator schemaValidator = new SchemaValidator(objectMapper);
    private ExtractResponseValidator responseValidator;
    private SchemaModel model;
    private Map<String, List<EvidenceBlock>> evidenceByPath;

    @BeforeEach
    void setUp() throws Exception {
        responseValidator = new ExtractResponseValidator(objectMapper, schemaValidator);
        model = schemaValidator.validateAndNormalize(objectMapper.readTree("""
                {
                  "type":"object",
                  "properties":{
                    "basic_info":{
                      "type":"object",
                      "properties":{
                        "contract_no":{"type":"string"},
                        "sign_date":{"type":["string","null"]}
                      }
                    },
                    "items":{
                      "type":"array",
                      "items":{
                        "type":"object",
                        "properties":{"item_name":{"type":"string"}}
                      }
                    }
                  }
                }
                """));
        evidenceByPath = Map.of(
                "/basic_info/contract_no",
                List.of(new EvidenceBlock(17L, 10L, 20L, "合同.pdf", 3, "PARAGRAPH", "合同编号：PO-2026-001")),
                "/items/*/item_name",
                List.of(new EvidenceBlock(24L, 10L, 20L, "合同.pdf", 8, "TABLE", "不锈钢板")));
    }

    @Test
    void shouldAcceptValidResponseAndFillMissingFields() {
        ValidatedExtractResponse response = responseValidator.validate("""
                {
                  "results":[
                    {
                      "schemaPath":"/basic_info/contract_no",
                      "instancePath":"",
                      "value":"PO-2026-001",
                      "status":"FOUND",
                      "confidence":0.98,
                      "evidenceBlockIds":[17]
                    },
                    {
                      "schemaPath":"/items/*/item_name",
                      "instancePath":"/items/0",
                      "value":"不锈钢板",
                      "status":"FOUND",
                      "confidence":0.93,
                      "evidenceBlockIds":[24]
                    }
                  ],
                  "warnings":[]
                }
                """, model, evidenceByPath);

        assertThat(response.results()).hasSize(3);
        ValidatedResult signDate = response.results().stream()
                .filter(result -> result.schemaPath().equals("/basic_info/sign_date"))
                .findFirst()
                .orElseThrow();
        assertThat(signDate.status()).isEqualTo("NOT_FOUND");
        assertThat(signDate.value().isNull()).isTrue();
        assertThat(response.warnings()).anyMatch(warning -> warning.contains("sign_date"));
    }

    @Test
    void shouldRejectUnknownSchemaPath() {
        assertThatThrownBy(() -> responseValidator.validate("""
                {"results":[{"schemaPath":"/unknown","instancePath":"","value":"x","status":"FOUND",
                "confidence":0.9,"evidenceBlockIds":[]}],"warnings":[]}
                """, model, evidenceByPath))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未定义");
    }

    @Test
    void shouldRejectEvidenceNotProvidedForField() {
        assertThatThrownBy(() -> responseValidator.validate("""
                {"results":[{"schemaPath":"/basic_info/contract_no","instancePath":"","value":"x",
                "status":"FOUND","confidence":0.9,"evidenceBlockIds":[99]}],"warnings":[]}
                """, model, evidenceByPath))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("证据块");
    }

    @Test
    void shouldRejectValueTypeMismatch() {
        assertThatThrownBy(() -> responseValidator.validate("""
                {"results":[{"schemaPath":"/items/*/item_name","instancePath":"/items/0","value":123,
                "status":"FOUND","confidence":0.9,"evidenceBlockIds":[24]}],"warnings":[]}
                """, model, evidenceByPath))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("类型");
    }

    @Test
    void shouldRejectNotFoundWithEvidence() {
        assertThatThrownBy(() -> responseValidator.validate("""
                {"results":[{"schemaPath":"/basic_info/contract_no","instancePath":"","value":null,
                "status":"NOT_FOUND","confidence":null,"evidenceBlockIds":[17]}],"warnings":[]}
                """, model, evidenceByPath))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("NOT_FOUND");
    }
}
