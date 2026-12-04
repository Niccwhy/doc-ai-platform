package cn.edu.zjut.backend.parsing.service;

import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentEmbeddingService {

    private static final int DIMENSIONS = 1024;
    private static final int BATCH_SIZE = 32;

    private final EmbeddingModel embeddingModel;

    public List<String> embed(List<ParsedBlock> blocks) {
        List<String> embeddings = new ArrayList<>(Collections.nCopies(blocks.size(), null));
        for (int batchStart = 0; batchStart < blocks.size(); batchStart += BATCH_SIZE) {
            int batchEnd = Math.min(batchStart + BATCH_SIZE, blocks.size());
            List<Integer> blockIndexes = new ArrayList<>();
            List<String> contents = new ArrayList<>();
            for (int blockIndex = batchStart; blockIndex < batchEnd; blockIndex++) {
                String content = blocks.get(blockIndex).content();
                if (content != null && !content.isBlank()) {
                    blockIndexes.add(blockIndex);
                    contents.add(content);
                }
            }
            if (contents.isEmpty()) {
                continue;
            }

            List<float[]> vectors = embeddingModel.embed(contents);
            if (vectors == null || vectors.size() != contents.size()) {
                throw new IllegalStateException("Embedding 模型返回数量与文本块数量不一致");
            }
            for (int resultIndex = 0; resultIndex < vectors.size(); resultIndex++) {
                embeddings.set(blockIndexes.get(resultIndex), toVectorLiteral(vectors.get(resultIndex)));
            }
        }
        return embeddings;
    }

    private String toVectorLiteral(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            throw new IllegalStateException("Embedding 向量维度必须为 " + DIMENSIONS);
        }
        StringBuilder literal = new StringBuilder("[");
        for (int index = 0; index < vector.length; index++) {
            if (!Float.isFinite(vector[index])) {
                throw new IllegalStateException("Embedding 向量包含非有限数值");
            }
            if (index > 0) {
                literal.append(',');
            }
            literal.append(vector[index]);
        }
        return literal.append(']').toString();
    }
}