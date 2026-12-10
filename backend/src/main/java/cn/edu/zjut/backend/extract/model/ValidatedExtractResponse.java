package cn.edu.zjut.backend.extract.model;

import java.util.List;

public record ValidatedExtractResponse(List<ValidatedResult> results, List<String> warnings) {
}
