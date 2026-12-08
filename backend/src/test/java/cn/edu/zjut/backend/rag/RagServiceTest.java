package cn.edu.zjut.backend.rag;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.rag.dto.RagQueryResult;
import cn.edu.zjut.backend.rag.dto.RetrievedEvidence;
import cn.edu.zjut.backend.rag.mapper.RagSearchMapper;
import cn.edu.zjut.backend.rag.service.RagService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;

    @Mock
    private RagSearchMapper ragSearchMapper;

    @InjectMocks
    private RagService ragService;

    @Test
    void shouldEmbedQueriesAndSearchOnlyTaskSources() {
        String query = "查找合同中的付款期限";
        float[] vector = new float[1024];
        vector[0] = 0.25f;
        RetrievedEvidence evidence = new RetrievedEvidence();
        evidence.setBlockId(31L);
        when(embeddingModel.embed(List.of(query))).thenReturn(List.of(vector));
        when(ragSearchMapper.searchTaskSources(eq(12L), anyString(), eq(5)))
                .thenReturn(List.of(evidence));

        List<RagQueryResult> results = ragService.retrieveForTask(12L, List.of(query), null);

        assertEquals(1, results.size());
        assertEquals(query, results.get(0).query());
        assertEquals(31L, results.get(0).results().get(0).getBlockId());
        verify(ragSearchMapper).searchTaskSources(eq(12L), anyString(), eq(5));
    }

    @Test
    void shouldRejectInvalidQueryWithoutCallingEmbeddingModel() {
        assertThrows(BizException.class, () -> ragService.retrieveForTask(12L, List.of("  "), null));

        verify(embeddingModel, never()).embed(org.mockito.ArgumentMatchers.<String>anyList());
        verify(ragSearchMapper, never()).searchTaskSources(eq(12L), anyString(), eq(5));
    }

    @Test
    void shouldRejectUnexpectedEmbeddingDimension() {
        when(embeddingModel.embed(List.of("付款期限"))).thenReturn(List.of(new float[3]));

        assertThrows(BizException.class, () -> ragService.retrieveForTask(12L, List.of("付款期限"), null));
        verify(ragSearchMapper, never()).searchTaskSources(eq(12L), anyString(), eq(5));
    }
}