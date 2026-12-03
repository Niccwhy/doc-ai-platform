package cn.edu.zjut.backend.document;

import cn.edu.zjut.backend.auth.entity.SysUser;
import cn.edu.zjut.backend.auth.mapper.SysUserMapper;
import cn.edu.zjut.backend.common.PageResult;
import cn.edu.zjut.backend.document.dto.DocumentDetailResponse;
import cn.edu.zjut.backend.document.dto.DocumentDownload;
import cn.edu.zjut.backend.document.dto.DocumentListItemResponse;
import cn.edu.zjut.backend.document.dto.DocumentPreviewResponse;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.document.mapper.SysTagMapper;
import cn.edu.zjut.backend.document.service.DocumentAssetService;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.parsing.entity.DocumentBlock;
import cn.edu.zjut.backend.parsing.mapper.DocumentBlockMapper;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.storage.dto.StoredObject;
import cn.edu.zjut.backend.storage.service.MinioStorageService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentAssetServiceTest {

    @Mock
    private DocumentMapper documentMapper;
    @Mock
    private DocumentVersionMapper documentVersionMapper;
    @Mock
    private DocumentBlockMapper documentBlockMapper;
    @Mock
    private SysTagMapper sysTagMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private MinioStorageService minioStorageService;
    @Mock
    private TenantAccessChecker tenantAccessChecker;

    private DocumentAssetService documentAssetService;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Document.class);
    }

    @BeforeEach
    void setUp() {
        documentAssetService = new DocumentAssetService(documentMapper, documentVersionMapper,
                documentBlockMapper, sysTagMapper, sysUserMapper, minioStorageService,
                tenantAccessChecker, new ObjectMapper());
        UserContextHolder.set(new UserContext(9L, 3L, "processor", "PROCESSOR"));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldListOnlyDocumentsInCurrentDepartment() {
        Document document = document(10L, 3L);
        DocumentVersion version = version(20L, 10L);
        SysUser uploader = new SysUser();
        uploader.setId(9L);
        uploader.setRealName("张三");
        Page<Document> page = new Page<>(1, 10);
        page.setRecords(List.of(document));
        page.setTotal(1);
        when(documentMapper.selectPage(any(), any())).thenReturn(page);
        when(documentVersionMapper.selectList(any())).thenReturn(List.of(version));
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of(uploader));

        PageResult<DocumentListItemResponse> result =
                documentAssetService.listDocuments("SOURCE", "合同", 1, 10);

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getList()).hasSize(1);
        assertThat(result.getList().getFirst().currentVersionId()).isEqualTo(20L);
        assertThat(result.getList().getFirst().uploaderName()).isEqualTo("张三");
        ArgumentCaptor<LambdaQueryWrapper<Document>> wrapperCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(documentMapper).selectPage(any(), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment()).contains("dept_id");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values()).contains(3L);
    }

    @Test
    void shouldReturnNotFoundWhenDocumentBelongsToAnotherDepartment() {
        when(documentMapper.selectOne(any())).thenReturn(null);

        BizException exception = catchThrowableOfType(
                () -> documentAssetService.getDocumentDetail(10L), BizException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getCode()).isEqualTo(404);
    }

    @Test
    void shouldPreviewBlocksWithSourceLocation() {
        Document document = document(10L, 3L);
        DocumentVersion version = version(20L, 10L);
        DocumentBlock block = new DocumentBlock();
        block.setId(30L);
        block.setDocumentVersionId(20L);
        block.setBlockIndex(0);
        block.setBlockType("PARAGRAPH");
        block.setContent("合同金额为 100 万元");
        block.setSourceLocation("{\"type\":\"PDF\",\"pageNo\":2}");
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(documentVersionMapper.selectOne(any())).thenReturn(version);
        when(documentBlockMapper.selectPreviewByVersionId(20L)).thenReturn(List.of(block));

        DocumentPreviewResponse preview = documentAssetService.preview(10L, null);

        assertThat(preview.versionId()).isEqualTo(20L);
        assertThat(preview.blocks()).hasSize(1);
        assertThat(preview.blocks().getFirst().sourceLocation().get("type").asText()).isEqualTo("PDF");
        assertThat(preview.blocks().getFirst().sourceLocation().get("pageNo").asInt()).isEqualTo(2);
    }

    @Test
    void shouldPrepareDownloadFromStoredObject() {
        Document document = document(10L, 3L);
        DocumentVersion version = version(20L, 10L);
        version.setStorageKey("dept/3/source/file.pdf");
        byte[] content = "pdf-content".getBytes();
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(documentVersionMapper.selectOne(any())).thenReturn(version);
        when(minioStorageService.getObjectWithMetadata("dept/3/source/file.pdf"))
                .thenReturn(new StoredObject(new ByteArrayInputStream(content), content.length, null));

        DocumentDownload download = documentAssetService.prepareDownload(10L, 20L);

        assertThat(download.fileName()).isEqualTo("合同.pdf");
        assertThat(download.contentType()).isEqualTo("application/pdf");
        assertThat(download.contentLength()).isEqualTo(content.length);
    }

    @Test
    void shouldReturnDetailWithVersionsAndTags() {
        Document document = document(10L, 3L);
        DocumentVersion version = version(20L, 10L);
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(documentVersionMapper.selectList(any())).thenReturn(List.of(version));
        when(sysUserMapper.selectById(9L)).thenReturn(new SysUser());
        when(sysTagMapper.selectByDocumentInDept(10L, 3L)).thenReturn(List.of());

        DocumentDetailResponse detail = documentAssetService.getDocumentDetail(10L);

        assertThat(detail.documentId()).isEqualTo(10L);
        assertThat(detail.currentVersion()).isNotNull();
        assertThat(detail.currentVersion().id()).isEqualTo(20L);
        assertThat(detail.versions()).hasSize(1);
        assertThat(detail.tags()).isEmpty();
    }

    private static Document document(Long id, Long deptId) {
        Document document = new Document();
        document.setId(id);
        document.setDeptId(deptId);
        document.setUploaderId(9L);
        document.setFileName("合同.pdf");
        document.setFileCategory("SOURCE");
        document.setSourceType("WEB");
        return document;
    }

    private static DocumentVersion version(Long id, Long documentId) {
        DocumentVersion version = new DocumentVersion();
        version.setId(id);
        version.setDocumentId(documentId);
        version.setVersionNo(1);
        version.setFileSize(11L);
        version.setParseStatus("PARSED");
        version.setIsCurrent(1);
        return version;
    }
}
