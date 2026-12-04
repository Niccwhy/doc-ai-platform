package cn.edu.zjut.backend.parsing;

import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.parsing.service.DocumentBlockPersistenceService;
import cn.edu.zjut.backend.parsing.service.DocumentContentParser;
import cn.edu.zjut.backend.parsing.service.DocumentEmbeddingService;
import cn.edu.zjut.backend.parsing.service.DocumentParsingService;
import cn.edu.zjut.backend.storage.service.MinioStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentParsingServiceTest {

    @Mock
    private DocumentVersionMapper documentVersionMapper;
    @Mock
    private DocumentMapper documentMapper;
    @Mock
    private MinioStorageService minioStorageService;
    @Mock
    private DocumentContentParser documentContentParser;
    @Mock
    private DocumentEmbeddingService documentEmbeddingService;
    @Mock
    private DocumentBlockPersistenceService documentBlockPersistenceService;

    @InjectMocks
    private DocumentParsingService documentParsingService;

    @Test
    void shouldParseAndPersistBlocksForClaimedVersion() throws Exception {
        DocumentVersion version = new DocumentVersion();
        version.setId(22L);
        version.setDocumentId(5L);
        version.setStorageKey("dept/3/source/file.pdf");
        Document document = new Document();
        document.setFileName("文件.pdf");
        List<ParsedBlock> blocks = List.of(new ParsedBlock("PARAGRAPH", "文本内容", null, null));
        List<String> embeddings = List.of("[0.1]");
        when(documentVersionMapper.claimForParsing(22L)).thenReturn(1);
        when(documentVersionMapper.selectById(22L)).thenReturn(version);
        when(documentMapper.selectById(5L)).thenReturn(document);
        when(minioStorageService.getObject(version.getStorageKey()))
                .thenReturn(new ByteArrayInputStream(new byte[]{1}));
        when(documentContentParser.parse(any(), eq("文件.pdf"))).thenReturn(blocks);
        when(documentEmbeddingService.embed(blocks)).thenReturn(embeddings);

        documentParsingService.parseAsync(22L);

        verify(documentEmbeddingService).embed(blocks);
        verify(documentBlockPersistenceService).replaceParsedBlocks(22L, blocks, embeddings);
        verify(documentVersionMapper, never()).markParseFailed(22L);
    }

    @Test
    void shouldMarkVersionFailedWhenParsingThrows() throws Exception {
        DocumentVersion version = new DocumentVersion();
        version.setId(22L);
        version.setDocumentId(5L);
        version.setStorageKey("dept/3/source/file.pdf");
        Document document = new Document();
        document.setFileName("损坏.pdf");
        when(documentVersionMapper.claimForParsing(22L)).thenReturn(1);
        when(documentVersionMapper.selectById(22L)).thenReturn(version);
        when(documentMapper.selectById(5L)).thenReturn(document);
        when(minioStorageService.getObject(version.getStorageKey()))
                .thenReturn(new ByteArrayInputStream(new byte[]{1}));
        when(documentContentParser.parse(any(), eq("损坏.pdf")))
                .thenThrow(new IllegalArgumentException("bad document"));

        documentParsingService.parseAsync(22L);

        verify(documentVersionMapper).markParseFailed(22L);
        verify(documentEmbeddingService, never()).embed(any());
        verify(documentBlockPersistenceService, never()).replaceParsedBlocks(eq(22L), any(), any());
    }

    @Test
    void shouldNotParseVersionIfAnotherWorkerAlreadyClaimedIt() {
        when(documentVersionMapper.claimForParsing(22L)).thenReturn(0);

        documentParsingService.parseAsync(22L);

        verify(documentVersionMapper, never()).selectById(22L);
        verify(minioStorageService, never()).getObject(any());
    }
}
