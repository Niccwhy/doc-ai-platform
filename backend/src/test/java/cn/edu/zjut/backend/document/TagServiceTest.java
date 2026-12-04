package cn.edu.zjut.backend.document;

import cn.edu.zjut.backend.document.dto.TagResponse;
import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.SysTag;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentTagRelMapper;
import cn.edu.zjut.backend.document.mapper.SysTagMapper;
import cn.edu.zjut.backend.document.service.TagService;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TagServiceTest {

    @Mock
    private SysTagMapper sysTagMapper;
    @Mock
    private DocumentMapper documentMapper;
    @Mock
    private DocumentTagRelMapper documentTagRelMapper;
    @Mock
    private TenantAccessChecker tenantAccessChecker;

    private TagService tagService;

    @BeforeEach
    void setUp() {
        tagService = new TagService(sysTagMapper, documentMapper, documentTagRelMapper, tenantAccessChecker);
        UserContextHolder.set(new UserContext(9L, 3L, "alice", "DISPATCHER"));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void shouldCreateTrimmedTagInCurrentDepartment() {
        when(sysTagMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            SysTag tag = invocation.getArgument(0);
            tag.setId(12L);
            return 1;
        }).when(sysTagMapper).insert(any(SysTag.class));

        TagResponse response = tagService.createTag("  合同  ");

        assertThat(response.id()).isEqualTo(12L);
        assertThat(response.tagName()).isEqualTo("合同");
        verify(sysTagMapper).insert(any(SysTag.class));
    }

    @Test
    void shouldRejectDuplicateTagNameInCurrentDepartment() {
        when(sysTagMapper.selectCount(any())).thenReturn(1L);

        BizException exception = catchThrowableOfType(
                () -> tagService.createTag("合同"), BizException.class);

        assertThat(exception.getCode()).isEqualTo(409);
        verify(sysTagMapper, never()).insert(any(SysTag.class));
    }

    @Test
    void shouldRejectBlankTagName() {
        BizException exception = catchThrowableOfType(
                () -> tagService.createTag("   "), BizException.class);

        assertThat(exception.getCode()).isEqualTo(400);
        verifyNoInteractions(sysTagMapper, documentMapper, documentTagRelMapper);
    }

    @Test
    void shouldRejectDocumentOutsideCurrentDepartment() {
        when(documentMapper.selectOne(any())).thenReturn(null);

        BizException exception = catchThrowableOfType(
                () -> tagService.addDocumentTag(100L, 12L), BizException.class);

        assertThat(exception.getCode()).isEqualTo(404);
        verify(sysTagMapper, never()).selectOne(any());
        verify(documentTagRelMapper, never()).insertIfAbsent(any(), any());
    }

    @Test
    void shouldRejectTagOutsideCurrentDepartment() {
        Document document = new Document();
        document.setId(100L);
        document.setDeptId(3L);
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(sysTagMapper.selectOne(any())).thenReturn(null);

        BizException exception = catchThrowableOfType(
                () -> tagService.addDocumentTag(100L, 12L), BizException.class);

        assertThat(exception.getCode()).isEqualTo(404);
        verify(documentTagRelMapper, never()).insertIfAbsent(any(), any());
    }

    @Test
    void shouldAddDocumentTagIdempotently() {
        Document document = new Document();
        document.setId(100L);
        document.setDeptId(3L);
        SysTag tag = new SysTag();
        tag.setId(12L);
        tag.setDeptId(3L);
        when(documentMapper.selectOne(any())).thenReturn(document);
        when(sysTagMapper.selectOne(any())).thenReturn(tag);
        when(documentTagRelMapper.insertIfAbsent(100L, 12L)).thenReturn(0);

        tagService.addDocumentTag(100L, 12L);

        verify(documentTagRelMapper).insertIfAbsent(eq(100L), eq(12L));
    }
}
