package cn.edu.zjut.backend.document.service;

import cn.edu.zjut.backend.document.dto.TagResponse;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentTagRel;
import cn.edu.zjut.backend.document.entity.SysTag;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentTagRelMapper;
import cn.edu.zjut.backend.document.mapper.SysTagMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TagService {

    private final SysTagMapper sysTagMapper;
    private final DocumentMapper documentMapper;
    private final DocumentTagRelMapper documentTagRelMapper;
    private final TenantAccessChecker tenantAccessChecker;

    public List<TagResponse> listTags() {
        UserContext user = requireTagOperator();
        return sysTagMapper.selectList(new LambdaQueryWrapper<SysTag>()
                        .eq(SysTag::getDeptId, user.deptId())
                        .orderByAsc(SysTag::getTagName)
                        .orderByAsc(SysTag::getId))
                .stream()
                .map(TagService::toResponse)
                .toList();
    }

    @Transactional
    public TagResponse createTag(String requestedName) {
        UserContext user = requireTagOperator();
        String tagName = normalizeTagName(requestedName);
        ensureNameAvailable(user.deptId(), tagName, null);

        SysTag tag = new SysTag();
        tag.setDeptId(user.deptId());
        tag.setTagName(tagName);
        try {
            sysTagMapper.insert(tag);
        } catch (DataIntegrityViolationException exception) {
            throw new BizException(409, "当前部门已存在同名标签", exception);
        }
        return toResponse(tag);
    }

    @Transactional
    public TagResponse renameTag(Long tagId, String requestedName) {
        UserContext user = requireTagOperator();
        SysTag tag = findTag(tagId, user.deptId());
        String tagName = normalizeTagName(requestedName);
        ensureNameAvailable(user.deptId(), tagName, tagId);

        tag.setTagName(tagName);
        try {
            sysTagMapper.updateById(tag);
        } catch (DataIntegrityViolationException exception) {
            throw new BizException(409, "当前部门已存在同名标签", exception);
        }
        return toResponse(tag);
    }

    @Transactional
    public void deleteTag(Long tagId) {
        UserContext user = requireTagOperator();
        findTag(tagId, user.deptId());
        sysTagMapper.deleteById(tagId);
    }

    public List<TagResponse> listDocumentTags(Long documentId) {
        UserContext user = requireTagOperator();
        findDocument(documentId, user.deptId());
        return sysTagMapper.selectByDocumentInDept(documentId, user.deptId())
                .stream()
                .map(TagService::toResponse)
                .toList();
    }

    @Transactional
    public void addDocumentTag(Long documentId, Long tagId) {
        UserContext user = requireTagOperator();
        findDocument(documentId, user.deptId());
        findTag(tagId, user.deptId());
        documentTagRelMapper.insertIfAbsent(documentId, tagId);
    }

    @Transactional
    public void removeDocumentTag(Long documentId, Long tagId) {
        UserContext user = requireTagOperator();
        findDocument(documentId, user.deptId());
        findTag(tagId, user.deptId());
        documentTagRelMapper.delete(new LambdaQueryWrapper<DocumentTagRel>()
                .eq(DocumentTagRel::getDocumentId, documentId)
                .eq(DocumentTagRel::getTagId, tagId));
    }

    private UserContext requireTagOperator() {
        UserContext user = UserContextHolder.getRequired();
        tenantAccessChecker.requireAnyRole("ADMIN", "DISPATCHER");
        tenantAccessChecker.requireSameDepartment(user.deptId());
        return user;
    }

    private SysTag findTag(Long tagId, Long deptId) {
        SysTag tag = sysTagMapper.selectOne(new LambdaQueryWrapper<SysTag>()
                .eq(SysTag::getId, tagId)
                .eq(SysTag::getDeptId, deptId));
        if (tag == null) {
            throw new BizException(404, "标签不存在");
        }
        return tag;
    }

    private Document findDocument(Long documentId, Long deptId) {
        Document document = documentMapper.selectOne(new LambdaQueryWrapper<Document>()
                .eq(Document::getId, documentId)
                .eq(Document::getDeptId, deptId)
                .isNull(Document::getDeletedAt));
        if (document == null) {
            throw new BizException(404, "文档不存在");
        }
        return document;
    }

    private void ensureNameAvailable(Long deptId, String tagName, Long excludedTagId) {
        LambdaQueryWrapper<SysTag> query = new LambdaQueryWrapper<SysTag>()
                .eq(SysTag::getDeptId, deptId)
                .eq(SysTag::getTagName, tagName);
        if (excludedTagId != null) {
            query.ne(SysTag::getId, excludedTagId);
        }
        if (sysTagMapper.selectCount(query) > 0) {
            throw new BizException(409, "当前部门已存在同名标签");
        }
    }

    private static String normalizeTagName(String requestedName) {
        if (requestedName == null) {
            throw new BizException(400, "标签名不能为空");
        }
        String tagName = requestedName.strip();
        if (tagName.isEmpty()) {
            throw new BizException(400, "标签名不能为空");
        }
        if (tagName.length() > 64) {
            throw new BizException(400, "标签名不能超过 64 个字符");
        }
        return tagName;
    }

    private static TagResponse toResponse(SysTag tag) {
        return new TagResponse(tag.getId(), tag.getTagName(), tag.getCreatedAt());
    }
}
