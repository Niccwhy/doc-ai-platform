package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.extract.model.FieldQuery;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.extract.service.ExtractQueryBuilder;
import cn.edu.zjut.backend.extract.service.SchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractQueryBuilderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SchemaValidator validator = new SchemaValidator(objectMapper);
    private final ExtractQueryBuilder queryBuilder = new ExtractQueryBuilder();

    @Test
    void shouldBuildDeterministicQueryFromTitleTrailAndDescription() throws Exception {
        SchemaModel model = validator.validateAndNormalize(objectMapper.readTree("""
                {
                  "type":"object",
                  "title":"采购合同",
                  "properties":{
                    "basic_info":{
                      "type":"object",
                      "title":"基本信息",
                      "properties":{
                        "contract_no":{
                          "type":"string",
                          "title":"合同编号",
                          "description":"合同正文中明确标注的合同编号"
                        }
                      }
                    }
                  }
                }
                """));

        List<FieldQuery> queries = queryBuilder.build(model);

        assertThat(queries).hasSize(1);
        assertThat(queries.getFirst().field().schemaPath()).isEqualTo("/basic_info/contract_no");
        assertThat(queries.getFirst().query())
                .isEqualTo("采购合同 / 基本信息 / 合同编号：合同正文中明确标注的合同编号");
    }

    @Test
    void shouldPartitionQueriesIntoBatches() {
        List<Integer> values = IntStream.range(0, 10).boxed().toList();

        List<List<Integer>> batches = ExtractQueryBuilder.partition(values, 4);

        assertThat(batches).hasSize(3);
        assertThat(batches.get(0)).hasSize(4);
        assertThat(batches.get(1)).hasSize(4);
        assertThat(batches.get(2)).hasSize(2);
    }
}
