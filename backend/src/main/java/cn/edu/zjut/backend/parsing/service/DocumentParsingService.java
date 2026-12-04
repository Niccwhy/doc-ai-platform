package cn.edu.zjut.backend.parsing.service;

import cn.edu.zjut.backend.document.entity.Document;
import cn.edu.zjut.backend.document.entity.DocumentVersion;
import cn.edu.zjut.backend.document.mapper.DocumentMapper;
import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.storage.service.MinioStorageService;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentParsingService {

    private final DocumentVersionMapper documentVersionMapper;
    private final DocumentMapper documentMapper;
    private final MinioStorageService minioStorageService;
    private final DocumentContentParser documentContentParser;
    private final DocumentEmbeddingService documentEmbeddingService;
    private final DocumentBlockPersistenceService documentBlockPersistenceService;

    @Async("taskExecutor")
    public void parseAsync(Long versionId) {
        if (documentVersionMapper.claimForParsing(versionId) == 0) {
            return;
        }
        try {
            DocumentVersion version = documentVersionMapper.selectById(versionId);
            if (version == null) {
                throw new BizException(404, "文档版本不存在");
            }
            Document document = documentMapper.selectById(version.getDocumentId());
            if (document == null) {
                throw new BizException(404, "文档不存在");
            }

            List<ParsedBlock> parsedBlocks;
            try (InputStream inputStream = minioStorageService.getObject(version.getStorageKey())) {
                parsedBlocks = documentContentParser.parse(inputStream, document.getFileName());
            }
            List<String> embeddings = documentEmbeddingService.embed(parsedBlocks);
            documentBlockPersistenceService.replaceParsedBlocks(versionId, parsedBlocks, embeddings);
        } catch (Exception exception) {
            documentVersionMapper.markParseFailed(versionId);
            log.error("文档版本解析失败，versionId={}", versionId, exception);
        }
    }

    public void markSchedulingFailure(Long versionId, RuntimeException exception) {
        documentVersionMapper.markParseFailed(versionId);
        log.error("文档版本解析任务未能加入异步队列，versionId={}", versionId, exception);
    }
}
