package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.entity.ExtractResult;
import cn.edu.zjut.backend.extract.entity.ExtractResultEvidence;
import cn.edu.zjut.backend.extract.mapper.ExtractResultEvidenceMapper;
import cn.edu.zjut.backend.extract.mapper.ExtractResultMapper;
import cn.edu.zjut.backend.extract.model.ValidatedExtractResponse;
import cn.edu.zjut.backend.extract.model.ValidatedResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 保存抽取结果，并保留用户已人工修改的记录不被重新抽取覆盖。
 */
@Service
@RequiredArgsConstructor
public class ExtractResultPersistenceService {

    private final ExtractResultMapper extractResultMapper;
    private final ExtractResultEvidenceMapper evidenceMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public int save(Long taskId, ValidatedExtractResponse response) {
        Set<String> modifiedKeys = new HashSet<>();
        for (ExtractResult existing : extractResultMapper.selectByTask(taskId)) {
            if (Integer.valueOf(1).equals(existing.getIsModified())) {
                modifiedKeys.add(resultKey(existing.getSchemaPath(), existing.getInstancePath()));
            }
        }

        extractResultMapper.deleteUnmodifiedByTask(taskId);

        int inserted = 0;
        for (ValidatedResult result : response.results()) {
            if (modifiedKeys.contains(resultKey(result.schemaPath(), result.instancePath()))) {
                continue;
            }
            ExtractResult entity = new ExtractResult();
            entity.setTaskId(taskId);
            entity.setDocumentId(result.documentId());
            entity.setSchemaPath(result.schemaPath());
            entity.setInstancePath(result.instancePath());
            entity.setValueJson(writeValue(result.value()));
            entity.setStatus(result.status());
            entity.setConfidence(result.confidence());
            entity.setIsModified(0);
            extractResultMapper.insertResult(entity);

            int ordinal = 0;
            for (Long blockId : result.evidenceBlockIds()) {
                ExtractResultEvidence evidence = new ExtractResultEvidence();
                evidence.setResultId(entity.getId());
                evidence.setEvidenceBlockId(blockId);
                evidence.setOrdinal(ordinal++);
                evidenceMapper.insertEvidence(evidence);
            }
            inserted++;
        }
        return inserted;
    }

    private String writeValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "抽取结果序列化失败", exception);
        }
    }

    private static String resultKey(String schemaPath, String instancePath) {
        return schemaPath + "\u0000" + instancePath;
    }
}
