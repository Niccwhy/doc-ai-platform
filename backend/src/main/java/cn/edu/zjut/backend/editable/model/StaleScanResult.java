package cn.edu.zjut.backend.editable.model;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

public record StaleScanResult(ObjectNode workContent, List<StaleRef> staleRefs) {
}
