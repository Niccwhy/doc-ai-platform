package cn.edu.zjut.backend.document.service;

import cn.edu.zjut.backend.document.dto.DocumentVersionResponse;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.task.entity.TaskDocumentRel;
import cn.edu.zjut.backend.task.mapper.TaskDocumentRelMapper;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentVersionService {

    private final DocumentMapper documentMapper;
    private final DocumentVersionMapper documentVersionMapper;
    private final TaskDocumentRelMapper taskDocumentRelMapper;
    private final TaskMapper taskMapper;

    public Document findTargetDocument(Long deptId, Long documentId) {
        if (documentId == null) {
            throw new BizException(400, "追加旧文件版本时必须指定 targetDocumentId");
        }
        Document document = documentMapper.selectOne(new LambdaQueryWrapper<Document>()
                .eq(Document::getId, documentId)
                .eq(Document::getDeptId, deptId)
                .isNull(Document::getDeletedAt));
        if (document == null) {
            throw new BizException(404, "目标旧文件不存在或不属于当前部门");
        }
        return document;
    }

    @Transactional
    public DocumentVersion append(Document target, DocumentVersion version) {
        DocumentVersion current = documentVersionMapper.selectOne(new LambdaQueryWrapper<DocumentVersion>()
                .eq(DocumentVersion::getDocumentId, target.getId())
                .eq(DocumentVersion::getIsCurrent, 1)
                .orderByDesc(DocumentVersion::getVersionNo)
                .last("LIMIT 1"));
        if (current == null) {
            throw new BizException(409, "目标旧文件没有可追加的当前版本");
        }

        List<TaskDocumentRel> relations = taskDocumentRelMapper.selectList(new LambdaQueryWrapper<TaskDocumentRel>()
                .eq(TaskDocumentRel::getDocumentId, target.getId())
                .eq(TaskDocumentRel::getDocumentVersionId, current.getId()));

        documentVersionMapper.update(null, new LambdaUpdateWrapper<DocumentVersion>()
                .eq(DocumentVersion::getId, current.getId())
                .set(DocumentVersion::getIsCurrent, 0));

        version.setDocumentId(target.getId());
        version.setVersionNo(current.getVersionNo() + 1);
        documentVersionMapper.insert(version);

        if (!relations.isEmpty()) {
            List<Long> taskIds = relations.stream()
                    .map(TaskDocumentRel::getTaskId)
                    .distinct()
                    .toList();
            taskMapper.update(null, new LambdaUpdateWrapper<cn.edu.zjut.backend.task.entity.Task>()
                    .in(cn.edu.zjut.backend.task.entity.Task::getId, taskIds)
                    .set(cn.edu.zjut.backend.task.entity.Task::getStatus, "NEEDS_RERUN"));
        }
        return version;
    }

    public List<DocumentVersionResponse> listVersions(Long deptId, Long documentId) {
        Document document = findTargetDocument(deptId, documentId);
        return documentVersionMapper.selectList(new LambdaQueryWrapper<DocumentVersion>()
                        .eq(DocumentVersion::getDocumentId, document.getId())
                        .orderByDesc(DocumentVersion::getVersionNo))
                .stream()
                .map(version -> new DocumentVersionResponse(
                        version.getId(), version.getDocumentId(), version.getVersionNo(), version.getFileSize(),
                        version.getSha256(), version.getParseStatus(), version.getIsCurrent(), version.getCreatedAt()))
                .toList();
    }
}
