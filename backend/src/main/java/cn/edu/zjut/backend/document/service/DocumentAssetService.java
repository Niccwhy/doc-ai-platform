package cn.edu.zjut.backend.document.service;

import cn.edu.zjut.backend.auth.entity.SysUser;
import cn.edu.zjut.backend.auth.mapper.SysUserMapper;
import cn.edu.zjut.backend.common.PageResult;
import cn.edu.zjut.backend.document.dto.DocumentBlockResponse;
import cn.edu.zjut.backend.document.dto.DocumentDetailResponse;
import cn.edu.zjut.backend.document.dto.DocumentDownload;
import cn.edu.zjut.backend.document.dto.DocumentListItemResponse;
import cn.edu.zjut.backend.document.dto.DocumentPreviewResponse;
import cn.edu.zjut.backend.document.dto.DocumentVersionResponse;
import cn.edu.zjut.backend.document.dto.TagResponse;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.entity.SysTag;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.document.mapper.SysTagMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.parsing.entity.DocumentBlock;
import cn.edu.zjut.backend.parsing.mapper.DocumentBlockMapper;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.storage.dto.StoredObject;
import cn.edu.zjut.backend.storage.service.MinioStorageService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 部门资产浏览：文件列表、详情、解析内容预览和下载。
 * 所有查询均以登录用户的部门作为隔离条件。
 */
@Service
@RequiredArgsConstructor
public class DocumentAssetService {

    private static final Set<String> FILTERABLE_CATEGORIES = Set.of("SOURCE", "TEMPLATE", "EXPORT");
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 100;

    private final DocumentMapper documentMapper;
    private final DocumentVersionMapper documentVersionMapper;
    private final DocumentBlockMapper documentBlockMapper;
    private final SysTagMapper sysTagMapper;
    private final SysUserMapper sysUserMapper;
    private final MinioStorageService minioStorageService;
    private final TenantAccessChecker tenantAccessChecker;
    private final ObjectMapper objectMapper;

    public PageResult<DocumentListItemResponse> listDocuments(String fileCategory, String keyword,
                                                              Integer pageNo, Integer pageSize) {
        UserContext user = requireViewer();
        int normalizedPageNo = normalizePageNo(pageNo);
        int normalizedPageSize = normalizePageSize(pageSize);
        String category = normalizeCategory(fileCategory);
        String search = StringUtils.hasText(keyword) ? keyword.strip() : null;

        LambdaQueryWrapper<Document> query = new LambdaQueryWrapper<Document>()
                .eq(Document::getDeptId, user.deptId())
                .isNull(Document::getDeletedAt)
                .eq(category != null, Document::getFileCategory, category)
                .like(search != null, Document::getFileName, search)
                .orderByDesc(Document::getCreatedAt)
                .orderByDesc(Document::getId);
        Page<Document> page = documentMapper.selectPage(
                new Page<>(normalizedPageNo, normalizedPageSize), query);

        Map<Long, DocumentVersion> currentVersions = loadCurrentVersions(page.getRecords());
        Map<Long, SysUser> uploaders = loadUsers(page.getRecords().stream()
                .map(Document::getUploaderId)
                .collect(Collectors.toSet()));

        List<DocumentListItemResponse> items = page.getRecords().stream()
                .map(document -> {
                    DocumentVersion version = currentVersions.get(document.getId());
                    SysUser uploader = uploaders.get(document.getUploaderId());
                    return new DocumentListItemResponse(
                            document.getId(),
                            document.getFileName(),
                            document.getFileCategory(),
                            document.getSourceType(),
                            document.getUploaderId(),
                            uploader == null ? null : uploader.getRealName(),
                            version == null ? null : version.getId(),
                            version == null ? null : version.getVersionNo(),
                            version == null ? null : version.getFileSize(),
                            version == null ? null : version.getParseStatus(),
                            document.getCreatedAt());
                })
                .toList();
        return PageResult.of(page.getTotal(), normalizedPageNo, normalizedPageSize, items);
    }

    public DocumentDetailResponse getDocumentDetail(Long documentId) {
        UserContext user = requireViewer();
        Document document = findDocument(user.deptId(), documentId);
        List<DocumentVersion> versions = listVersions(documentId);
        DocumentVersion current = versions.stream()
                .filter(version -> Integer.valueOf(1).equals(version.getIsCurrent()))
                .findFirst()
                .orElse(null);
        SysUser uploader = sysUserMapper.selectById(document.getUploaderId());
        List<TagResponse> tags = sysTagMapper.selectByDocumentInDept(documentId, user.deptId()).stream()
                .map(DocumentAssetService::toTagResponse)
                .toList();
        return new DocumentDetailResponse(
                document.getId(),
                document.getFileName(),
                document.getFileCategory(),
                document.getSourceType(),
                document.getUploaderId(),
                uploader == null ? null : uploader.getRealName(),
                document.getCreatedAt(),
                current == null ? null : toVersionResponse(current),
                versions.stream().map(DocumentAssetService::toVersionResponse).toList(),
                tags);
    }

    public DocumentPreviewResponse preview(Long documentId, Long versionId) {
        UserContext user = requireViewer();
        Document document = findDocument(user.deptId(), documentId);
        DocumentVersion version = findVersion(documentId, versionId);
        List<DocumentBlockResponse> blocks = documentBlockMapper.selectPreviewByVersionId(version.getId())
                .stream()
                .map(this::toBlockResponse)
                .toList();
        return new DocumentPreviewResponse(
                document.getId(),
                document.getFileName(),
                version.getId(),
                version.getVersionNo(),
                version.getParseStatus(),
                blocks);
    }

    public DocumentDownload prepareDownload(Long documentId, Long versionId) {
        UserContext user = requireViewer();
        Document document = findDocument(user.deptId(), documentId);
        DocumentVersion version = findVersion(documentId, versionId);
        if (!StringUtils.hasText(version.getStorageKey())) {
            throw new BizException(404, "文件版本缺少存储信息");
        }
        StoredObject storedObject = minioStorageService.getObjectWithMetadata(version.getStorageKey());
        return new DocumentDownload(
                document.getFileName(),
                resolveContentType(document.getFileName(), storedObject.contentType()),
                storedObject.size(),
                storedObject.stream());
    }

    private UserContext requireViewer() {
        UserContext user = UserContextHolder.getRequired();
        tenantAccessChecker.requireSameDepartment(user.deptId());
        return user;
    }

    private Document findDocument(Long deptId, Long documentId) {
        if (documentId == null) {
            throw new BizException(400, "documentId 不能为空");
        }
        Document document = documentMapper.selectOne(new LambdaQueryWrapper<Document>()
                .eq(Document::getId, documentId)
                .eq(Document::getDeptId, deptId)
                .isNull(Document::getDeletedAt));
        if (document == null) {
            throw new BizException(404, "文档不存在或不属于当前部门");
        }
        return document;
    }

    private List<DocumentVersion> listVersions(Long documentId) {
        return documentVersionMapper.selectList(new LambdaQueryWrapper<DocumentVersion>()
                .eq(DocumentVersion::getDocumentId, documentId)
                .orderByDesc(DocumentVersion::getVersionNo));
    }

    private DocumentVersion findVersion(Long documentId, Long versionId) {
        LambdaQueryWrapper<DocumentVersion> query = new LambdaQueryWrapper<DocumentVersion>()
                .eq(DocumentVersion::getDocumentId, documentId);
        if (versionId == null) {
            query.eq(DocumentVersion::getIsCurrent, 1);
        } else {
            query.eq(DocumentVersion::getId, versionId);
        }
        DocumentVersion version = documentVersionMapper.selectOne(
                query.orderByDesc(DocumentVersion::getVersionNo).last("LIMIT 1"));
        if (version == null) {
            throw new BizException(404, versionId == null ? "文档没有可用的当前版本" : "文档版本不存在");
        }
        return version;
    }

    private Map<Long, DocumentVersion> loadCurrentVersions(List<Document> documents) {
        List<Long> documentIds = documents.stream().map(Document::getId).toList();
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        return documentVersionMapper.selectList(new LambdaQueryWrapper<DocumentVersion>()
                        .in(DocumentVersion::getDocumentId, documentIds)
                        .eq(DocumentVersion::getIsCurrent, 1))
                .stream()
                .collect(Collectors.toMap(DocumentVersion::getDocumentId, Function.identity(),
                        (left, right) -> left));
    }

    private Map<Long, SysUser> loadUsers(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (left, right) -> left));
    }

    private DocumentBlockResponse toBlockResponse(DocumentBlock block) {
        return new DocumentBlockResponse(
                block.getId(),
                block.getBlockIndex(),
                block.getBlockType(),
                block.getContent(),
                readJson(block.getTableJson()),
                readJson(block.getSourceLocation()));
    }

    private JsonNode readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private static DocumentVersionResponse toVersionResponse(DocumentVersion version) {
        return new DocumentVersionResponse(
                version.getId(),
                version.getDocumentId(),
                version.getVersionNo(),
                version.getFileSize(),
                version.getSha256(),
                version.getParseStatus(),
                version.getIsCurrent(),
                version.getCreatedAt());
    }

    private static TagResponse toTagResponse(SysTag tag) {
        return new TagResponse(tag.getId(), tag.getTagName(), tag.getCreatedAt());
    }

    private static String normalizeCategory(String fileCategory) {
        if (!StringUtils.hasText(fileCategory)) {
            return null;
        }
        String category = fileCategory.trim().toUpperCase(Locale.ROOT);
        if (!FILTERABLE_CATEGORIES.contains(category)) {
            throw new BizException(400, "不支持的文件分类: " + fileCategory);
        }
        return category;
    }

    private static int normalizePageNo(Integer pageNo) {
        if (pageNo == null) {
            return 1;
        }
        if (pageNo < 1) {
            throw new BizException(400, "pageNo 必须大于等于 1");
        }
        return pageNo;
    }

    private static int normalizePageSize(Integer pageSize) {
        if (pageSize == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(400, "pageSize 必须在 1 到 100 之间");
        }
        return pageSize;
    }

    private static String resolveContentType(String fileName, String storedContentType) {
        if (StringUtils.hasText(storedContentType)) {
            try {
                return MediaType.parseMediaType(storedContentType).toString();
            } catch (InvalidMediaTypeException ignored) {
                // 忽略客户端上传时写入的非法 Content-Type，回退到按扩展名推断。
            }
        }
        return MediaTypeFactory.getMediaType(fileName)
                .map(MediaType::toString)
                .orElse(MediaType.APPLICATION_OCTET_STREAM_VALUE);
    }
}
