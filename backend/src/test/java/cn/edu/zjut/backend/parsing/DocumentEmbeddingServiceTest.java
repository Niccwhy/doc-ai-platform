package cn.edu.zjut.backend.parsing;

import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.parsing.service.DocumentEmbeddingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentEmbeddingServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;

    @InjectMocks
    private DocumentEmbeddingService documentEmbeddingService;

    @Test
    void shouldEmbedNonBlankBlocksAndPreserveBlankBlockPosition() {
        float[] vector = new float[1024];
        vector[0] = 0.25f;
        List<ParsedBlock> blocks = List.of(
                new ParsedBlock("PARAGRAPH", "有内容", null, null),
                new ParsedBlock("PARAGRAPH", "  ", null, null));
        when(embeddingModel.embed(List.of("有内容"))).thenReturn(List.of(vector));

        List<String> embeddings = documentEmbeddingService.embed(blocks);

        assertEquals(2, embeddings.size());
        assertTrue(embeddings.get(0).startsWith("[0.25,0.0,0.0"));
        assertNull(embeddings.get(1));
        verify(embeddingModel).embed(List.of("有内容"));
    }

    @Test
    void shouldRejectUnexpectedVectorDimension() {
        when(embeddingModel.embed(List.of("有内容"))).thenReturn(List.of(new float[3]));

        assertThrows(IllegalStateException.class, () -> documentEmbeddingService.embed(
                List.of(new ParsedBlock("PARAGRAPH", "有内容", null, null))));
    }

    @Test
    void shouldNotCallModelWhenAllBlocksAreBlank() {
        List<String> embeddings = documentEmbeddingService.embed(
                List.of(new ParsedBlock("PARAGRAPH", "", null, null)));

        assertNull(embeddings.get(0));
        verify(embeddingModel, never()).embed(org.mockito.ArgumentMatchers.<String>anyList());
    }
}