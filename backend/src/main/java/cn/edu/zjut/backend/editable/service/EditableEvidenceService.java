package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.editable.dto.EvidenceRefRow;
import cn.edu.zjut.backend.editable.mapper.EditableEvidenceMapper;
import cn.edu.zjut.backend.editable.model.EvidenceRef;
import cn.edu.zjut.backend.editable.model.StaleRef;
import cn.edu.zjut.backend.editable.model.StaleScanResult;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 活文档证据引用校验与 RERUN 过时引用扫描。
 */
@Service
@RequiredArgsConstructor
public class EditableEvidenceService {

    private final EditableEvidenceMapper evidenceMapper;
    private final TaskDocumentRelMapper taskDocumentRelMapper;

    public void validateAuthorized(Long taskId, Long deptId, List<EvidenceRef> refs) {
        if (refs == null || refs.isEmpty()) {
            return;
        }
        List<Long> blockIds = refs.stream()
                .map(EvidenceRef::blockId)
                .distinct()
                .toList();
        Set<EvidenceRef> authorized = evidenceMapper.selectAuthorizedRefs(taskId, deptId, blockIds)
                .stream()
                .map(row -> new EvidenceRef(
                        row.getDocumentId(), row.getDocumentVersionId(), row.getBlockId()))
                .collect(Collectors.toCollection(HashSet::new));
        for (EvidenceRef ref : refs) {
            if (!authorized.contains(ref)) {
                throw new BizException(400, "证据引用不属于任务授权范围: "
                        + ref.documentId() + "/" + ref.documentVersionId() + "/" + ref.blockId());
            }
        }
    }

    public StaleScanResult scanStale(Long taskId, ObjectNode content) {
        Map<Long, Long> currentVersions = taskDocumentRelMapper.selectList(
                        new LambdaQueryWrapper<TaskDocumentRel>()
                                .eq(TaskDocumentRel::getTaskId, taskId))
                .stream()
                .collect(Collectors.toMap(
                        TaskDocumentRel::getDocumentId,
                        TaskDocumentRel::getDocumentVersionId,
                        (left, right) -> left));
        ObjectNode workContent = content.deepCopy();
        List<StaleRef> staleRefs = new ArrayList<>();
        walkNode(workContent, "", currentVersions, staleRefs);
        return new StaleScanResult(workContent, List.copyOf(staleRefs));
    }

    private void walkNode(JsonNode node, String path, Map<Long, Long> currentVersions,
                          List<StaleRef> staleRefs) {
        if (node == null || !node.isObject()) {
            return;
        }
        ObjectNode object = (ObjectNode) node;
        JsonNode marks = object.get("marks");
        if (marks != null && marks.isArray()) {
            for (int markIndex = 0; markIndex < marks.size(); markIndex++) {
                JsonNode mark = marks.get(markIndex);
                if (!mark.isObject() || !"evidence".equals(text(mark, "type"))) {
                    continue;
                }
                JsonNode refs = mark.path("attrs").path("refs");
                if (!refs.isArray()) {
                    continue;
                }
                for (int refIndex = 0; refIndex < refs.size(); refIndex++) {
                    JsonNode ref = refs.get(refIndex);
                    if (!ref.isObject()) {
                        continue;
                    }
                    long documentId = ref.path("documentId").asLong(-1);
                    long versionId = ref.path("documentVersionId").asLong(-1);
                    Long currentVersionId = currentVersions.get(documentId);
                    if (currentVersionId == null || currentVersionId.longValue() != versionId) {
                        ((ObjectNode) ref).put("isStale", true);
                        staleRefs.add(new StaleRef(
                                path + "/marks/" + markIndex + "/attrs/refs/" + refIndex,
                                documentId,
                                currentVersionId));
                    }
                }
            }
        }
        JsonNode content = object.get("content");
        if (content != null && content.isArray()) {
            for (int index = 0; index < content.size(); index++) {
                walkNode(content.get(index), path + "/content/" + index, currentVersions, staleRefs);
            }
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }
}
