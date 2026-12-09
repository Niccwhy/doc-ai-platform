package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.editable.entity.EditableDoc;
import cn.edu.zjut.backend.editable.entity.EditableDocVersion;
import cn.edu.zjut.backend.editable.mapper.EditableDocMapper;
import cn.edu.zjut.backend.editable.mapper.EditableDocVersionMapper;
import cn.edu.zjut.backend.editable.model.CreatedEditableDoc;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 活文档及版本的持久化事务边界。
 */
@Service
@RequiredArgsConstructor
public class EditablePersistenceService {

    private final EditableDocMapper docMapper;
    private final EditableDocVersionMapper versionMapper;
    private final TaskMapper taskMapper;

    @Transactional
    public CreatedEditableDoc create(Long taskId, Long deptId, Long creatorId,
                                     String title, String contentJson) {
        EditableDoc doc = new EditableDoc();
        doc.setDeptId(deptId);
        doc.setCreatorId(creatorId);
        doc.setTitle(title);
        doc.setSourceTaskId(taskId);
        doc.setStatus("DRAFT");
        docMapper.insertDoc(doc);

        EditableDocVersion version = new EditableDocVersion();
        version.setEditableDocId(doc.getId());
        version.setVersionNo(1);
        version.setContentJson(contentJson);
        version.setOperationType("AI_GENERATE");
        version.setCreatedBy(creatorId);
        versionMapper.insertVersion(version);

        if (taskMapper.updateResultEditableDoc(taskId, deptId, doc.getId()) == 0) {
            throw new BizException(409, "任务已关联活文档");
        }
        return new CreatedEditableDoc(doc, version);
    }

    @Transactional
    public EditableDocVersion append(Long docId, Long expectedBaseVersionId, Long userId,
                                     String contentJson, String operationType) {
        EditableDocVersion current = versionMapper.selectCurrent(docId);
        if (current == null) {
            throw new BizException(404, "活文档没有可用版本");
        }
        if (!current.getId().equals(expectedBaseVersionId)) {
            throw new BizException(409, "活文档版本已变化，请刷新后重试");
        }

        EditableDocVersion version = new EditableDocVersion();
        version.setEditableDocId(docId);
        version.setVersionNo(current.getVersionNo() + 1);
        version.setContentJson(contentJson);
        version.setOperationType(operationType);
        version.setCreatedBy(userId);
        try {
            versionMapper.insertVersion(version);
        } catch (DataIntegrityViolationException exception) {
            throw new BizException(409, "活文档版本已变化，请刷新后重试", exception);
        }
        docMapper.touch(docId);
        return version;
    }

    @Transactional
    public EditableDocVersion rollback(Long docId, Long targetVersionId) {
        EditableDocVersion target = versionMapper.selectVersion(docId, targetVersionId);
        if (target == null) {
            throw new BizException(404, "目标版本不存在");
        }
        versionMapper.deleteAfterVersion(docId, target.getVersionNo());
        docMapper.touch(docId);
        return target;
    }
}
