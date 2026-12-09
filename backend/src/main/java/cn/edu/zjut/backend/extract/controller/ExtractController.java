package cn.edu.zjut.backend.extract.controller;

import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.extract.dto.ExecuteTaskResponse;
import cn.edu.zjut.backend.extract.dto.ExtractResultResponse;
import cn.edu.zjut.backend.extract.dto.UpdateExtractResultRequest;
import cn.edu.zjut.backend.extract.service.ExtractResultService;
import cn.edu.zjut.backend.extract.service.ExtractTaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
public class ExtractController {

    private final ExtractTaskService extractTaskService;
    private final ExtractResultService extractResultService;

    @PostMapping("/{taskId}/execute")
    public Result<ExecuteTaskResponse> execute(@PathVariable Long taskId) {
        return Result.success(extractTaskService.start(taskId));
    }

    @GetMapping("/{taskId}/extract-results")
    public Result<List<ExtractResultResponse>> getResults(@PathVariable Long taskId) {
        return Result.success(extractResultService.getResults(taskId));
    }

    @PatchMapping("/{taskId}/extract-results/{resultId}")
    public Result<Void> updateResult(@PathVariable Long taskId,
                                     @PathVariable Long resultId,
                                     @Valid @RequestBody UpdateExtractResultRequest request) {
        extractResultService.updateResult(taskId, resultId, request);
        return Result.success();
    }
}
