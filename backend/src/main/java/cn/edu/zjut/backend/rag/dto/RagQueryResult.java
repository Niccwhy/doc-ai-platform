package cn.edu.zjut.backend.rag.dto;

import java.util.List;

public record RagQueryResult(String query, List<RetrievedEvidence> results) {
}