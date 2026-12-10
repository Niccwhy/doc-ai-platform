package cn.edu.zjut.backend.extract.dto;

public record EvidenceBlock(
        Long blockId,
        Long documentId,
        Long documentVersionId,
        String fileName,
        Integer blockIndex,
        String blockType,
        String content) {
}
