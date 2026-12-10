package cn.edu.zjut.backend.editable.model;

public record StaleRef(String evidencePath, Long documentId, Long currentVersionId) {
}
