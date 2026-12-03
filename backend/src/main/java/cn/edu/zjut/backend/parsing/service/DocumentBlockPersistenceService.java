package cn.edu.zjut.backend.parsing.service;

import cn.edu.zjut.backend.document.mapper.DocumentVersionMapper;
import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.parsing.entity.DocumentBlock;
import cn.edu.zjut.backend.parsing.mapper.DocumentBlockMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentBlockPersistenceService {

    private final DocumentBlockMapper documentBlockMapper;
    private final DocumentVersionMapper documentVersionMapper;

    @Transactional
    public void replaceParsedBlocks(Long versionId, List<ParsedBlock> parsedBlocks, List<String> embeddings) {
        if (parsedBlocks.size() != embeddings.size()) {
            throw new IllegalArgumentException("解析块数量与向量数量不一致");
        }
        documentBlockMapper.deleteByVersionId(versionId);
        int index = 0;
        for (int blockIndex = 0; blockIndex < parsedBlocks.size(); blockIndex++) {
            ParsedBlock parsedBlock = parsedBlocks.get(blockIndex);
            DocumentBlock block = new DocumentBlock();
            block.setDocumentVersionId(versionId);
            block.setBlockIndex(index++);
            block.setBlockType(parsedBlock.blockType());
            block.setContent(parsedBlock.content());
            block.setTableJson(parsedBlock.tableJson());
            block.setSourceLocation(parsedBlock.sourceLocation());
            block.setEmbedding(embeddings.get(blockIndex));
            documentBlockMapper.insertParsedBlock(block);
        }
        documentVersionMapper.markParsed(versionId);
    }
}
