package cn.edu.zjut.backend.editable.model;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

public record TiptapContent(ObjectNode content, List<EvidenceRef> evidenceRefs, int nodeCount) {
}
