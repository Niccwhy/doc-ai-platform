package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.model.SchemaField;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.extract.service.SchemaValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaValidatorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private SchemaValidator validator;

    @BeforeEach
    void setUp() {
        validator = new SchemaValidator(objectMapper);
    }

    @Test
    void shouldBuildLeafPathsAndNormalizeAdditionalProperties() throws Exception {
        SchemaModel model = validator.validateAndNormalize(objectMapper.readTree("""
                {
                  "type": "object",
                  "title": "采购合同",
                  "properties": {
                    "basic_info": {
                      "type": "object",
                      "title": "基本信息",
                      "properties": {
                        "contract_no": {
                          "type": "string",
                          "title": "合同编号",
                          "description": "合同正文中明确标注的合同编号"
                        }
                      },
                      "required": ["contract_no"]
                    },
                    "items": {
                      "type": "array",
                      "title": "采购明细",
                      "items": {
                        "type": "object",
                        "properties": {
                          "item_name": {"type": "string", "title": "商品名称"}
                        }
                      }
                    }
                  }
                }
                """));

        assertThat(model.leaves()).containsKeys("/basic_info/contract_no", "/items/*/item_name");
        SchemaField contractNo = model.findField("/basic_info/contract_no");
        assertThat(contractNo.instancePattern()).isEmpty();
        assertThat(contractNo.types()).containsExactly("string");
        SchemaField itemName = model.findField("/items/*/item_name");
        assertThat(itemName.instancePattern()).containsExactly("items", "*");
        assertThat(model.normalizedSchema().get("additionalProperties").asBoolean()).isFalse();
        assertThat(model.normalizedSchema().at("/properties/basic_info/additionalProperties").asBoolean())
                .isFalse();
    }

    @Test
    void shouldRejectNonSnakeCaseKey() throws Exception {
        JsonNode schema = objectMapper.readTree("""
                {"type":"object","properties":{"ContractNo":{"type":"string"}}}
                """);

        assertThatThrownBy(() -> validator.validateAndNormalize(schema))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("snake_case");
    }

    @Test
    void shouldRejectUnsupportedKeyword() throws Exception {
        JsonNode schema = objectMapper.readTree("""
                {"type":"object","properties":{"a":{"$ref":"#/b"}}}
                """);

        assertThatThrownBy(() -> validator.validateAndNormalize(schema))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("$ref");
    }

    @Test
    void shouldRejectAdditionalPropertiesTrue() throws Exception {
        JsonNode schema = objectMapper.readTree("""
                {"type":"object","additionalProperties":true,"properties":{"a":{"type":"string"}}}
                """);

        assertThatThrownBy(() -> validator.validateAndNormalize(schema))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("additionalProperties");
    }

    @Test
    void shouldValidateValueTypeAndInstancePath() throws Exception {
        SchemaModel model = validator.validateAndNormalize(objectMapper.readTree("""
                {
                  "type":"object",
                  "properties":{
                    "items":{
                      "type":"array",
                      "items":{"type":"object","properties":{"quantity":{"type":"integer"}}}
                    }
                  }
                }
                """));
        SchemaField quantity = model.findField("/items/*/quantity");

        assertThatThrownBy(() -> validator.validateValue(quantity, objectMapper.readTree("\"三\"")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("类型");
        assertThatCode(() -> validator.validateInstancePath(quantity, "/items/0"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validateInstancePath(quantity, "/items/x"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void shouldRejectArrayRoot() throws Exception {
        JsonNode schema = objectMapper.readTree("""
                {"type":"array","items":{"type":"string"}}
                """);

        assertThatThrownBy(() -> validator.validateAndNormalize(schema))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("根节点");
    }
}
