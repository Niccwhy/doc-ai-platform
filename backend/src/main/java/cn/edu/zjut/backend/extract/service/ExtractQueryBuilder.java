package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.extract.model.FieldQuery;
import cn.edu.zjut.backend.extract.model.SchemaField;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * P1 的检索查询由字段自身的标题和说明确定性生成，不调用模型规划。
 */
@Component
public class ExtractQueryBuilder {

    private static final int MAX_QUERY_LENGTH = 2000;

    public List<FieldQuery> build(SchemaModel model) {
        return model.leaves().values().stream()
                .map(field -> new FieldQuery(field, buildQuery(field)))
                .toList();
    }

    public static <T> List<List<T>> partition(List<T> values, int batchSize) {
        List<List<T>> batches = new ArrayList<>();
        for (int start = 0; start < values.size(); start += batchSize) {
            int end = Math.min(start + batchSize, values.size());
            batches.add(List.copyOf(values.subList(start, end)));
        }
        return List.copyOf(batches);
    }

    private String buildQuery(SchemaField field) {
        String title = field.titleTrail().isEmpty()
                ? field.title()
                : String.join(" / ", field.titleTrail());
        String query = field.description() == null
                ? title
                : title + "：" + field.description();
        if (query.isBlank()) {
            query = field.schemaPath();
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            query = query.substring(0, MAX_QUERY_LENGTH);
        }
        return query;
    }
}
