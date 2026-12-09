package cn.edu.zjut.backend.extract.dto;

import java.util.List;

public record FieldEvidence(String schemaPath, List<EvidenceBlock> evidenceBlocks) {
}
