package cn.edu.zjut.backend.rag.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.rag.dto.RagQueryResult;
import cn.edu.zjut.backend.rag.dto.RetrievedEvidence;
import cn.edu.zjut.backend.rag.mapper.RagSearchMapper;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Service
public class RagService {

    private static final int EMBEDDING_DIMENSIONS = 1024;
    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 20;
    private static final int MAX_QUERIES = 8;
    private static final int MAX_QUERY_LENGTH = 2000;

    private final EmbeddingModel embeddingModel;
    private final RagSearchMapper ragSearchMapper;

    public RagService(EmbeddingModel embeddingModel, RagSearchMapper ragSearchMapper) {
        this.embeddingModel = embeddingModel;
        this.ragSearchMapper = ragSearchMapper;
    }

    public List<RagQueryResult> retrieveForTask(Long taskId, List<String> queries, Integer requestedTopK) {
        if (taskId == null || taskId <= 0) {
            throw new BizException(400, "任务 ID 无效");
        }
        if (queries == null || queries.isEmpty() || queries.size() > MAX_QUERIES) {
            throw new BizException(400, "查询数量必须在 1 到 " + MAX_QUERIES + " 之间");
        }
        int topK = requestedTopK == null ? DEFAULT_TOP_K : requestedTopK;
        if (topK < 1 || topK > MAX_TOP_K) {
            throw new BizException(400, "Top-K 必须在 1 到 " + MAX_TOP_K + " 之间");
        }

        List<String> normalizedQueries = normalizeQueries(queries);
        List<float[]> vectors;
        try {
            vectors = embeddingModel.embed(normalizedQueries);
        } catch (RuntimeException exception) {
            throw new BizException(502, "RAG 查询向量生成失败", exception);
        }
        if (vectors == null || vectors.size() != normalizedQueries.size()) {
            throw new BizException(502, "Embedding 模型返回数量与查询数量不一致");
        }

        List<String> vectorLiterals = vectors.stream().map(this::toVectorLiteral).toList();
        List<RagQueryResult> queryResults = new ArrayList<>(normalizedQueries.size());
        for (int index = 0; index < normalizedQueries.size(); index++) {
            List<RetrievedEvidence> results = ragSearchMapper.searchTaskSources(
                    taskId, vectorLiterals.get(index), topK);
            queryResults.add(new RagQueryResult(normalizedQueries.get(index), List.copyOf(results)));
        }
        return List.copyOf(queryResults);
    }

    private List<String> normalizeQueries(List<String> queries) {
        List<String> normalized = new ArrayList<>(queries.size());
        for (String query : queries) {
            if (!StringUtils.hasText(query) || query.strip().length() > MAX_QUERY_LENGTH) {
                throw new BizException(400, "查询文本不能为空且不能超过 " + MAX_QUERY_LENGTH + " 个字符");
            }
            normalized.add(query.strip());
        }
        return List.copyOf(normalized);
    }

    private String toVectorLiteral(float[] vector) {
        if (vector == null || vector.length != EMBEDDING_DIMENSIONS) {
            throw new BizException(502, "RAG 查询向量维度必须为 " + EMBEDDING_DIMENSIONS);
        }
        StringBuilder literal = new StringBuilder("[");
        for (int index = 0; index < vector.length; index++) {
            if (!Float.isFinite(vector[index])) {
                throw new BizException(502, "RAG 查询向量包含非有限数值");
            }
            if (index > 0) {
                literal.append(',');
            }
            literal.append(vector[index]);
        }
        return literal.append(']').toString();
    }
}