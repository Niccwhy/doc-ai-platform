package cn.edu.zjut.backend.task.controller;

import cn.edu.zjut.backend.common.PageResult;
import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.task.dto.AssignTaskRequest;
import cn.edu.zjut.backend.task.dto.CreateTaskRequest;
import cn.edu.zjut.backend.task.dto.TaskDetailResponse;
import cn.edu.zjut.backend.task.dto.TaskDocumentResponse;
import cn.edu.zjut.backend.task.dto.TaskSummaryResponse;
import cn.edu.zjut.backend.task.dto.UpdateTaskStatusRequest;
import cn.edu.zjut.backend.task.dto.WorkloadResponse;
import cn.edu.zjut.backend.task.service.TaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<TaskDetailResponse> createTask(@Valid @RequestBody CreateTaskRequest request) {
        return Result.success(taskService.createTask(request));
    }

    @GetMapping
    public Result<PageResult<TaskSummaryResponse>> listTasks(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        return Result.success(taskService.listTasks(
                status, taskType, assigneeId, keyword, pageNo, pageSize));
    }

    @GetMapping("/workload")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<List<WorkloadResponse>> listProcessorWorkload() {
        return Result.success(taskService.listProcessorWorkload());
    }

    @GetMapping("/{taskId}")
    public Result<TaskDetailResponse> getTaskDetail(@PathVariable Long taskId) {
        return Result.success(taskService.getTaskDetail(taskId));
    }

    @GetMapping("/{taskId}/documents")
    public Result<List<TaskDocumentResponse>> listTaskDocuments(@PathVariable Long taskId) {
        return Result.success(taskService.listTaskDocuments(taskId));
    }

    @PostMapping("/{taskId}/assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<TaskDetailResponse> assignTask(@PathVariable Long taskId,
                                                 @Valid @RequestBody AssignTaskRequest request) {
        return Result.success(taskService.assignTask(taskId, request.assigneeId()));
    }

    @PostMapping("/{taskId}/auto-assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<TaskDetailResponse> autoAssignTask(@PathVariable Long taskId) {
        return Result.success(taskService.autoAssignTask(taskId));
    }

    @PostMapping("/{taskId}/skip-assignment")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<TaskDetailResponse> skipAssignment(@PathVariable Long taskId) {
        return Result.success(taskService.skipAssignment(taskId));
    }

    @PatchMapping("/{taskId}/status")
    public Result<TaskDetailResponse> updateStatus(@PathVariable Long taskId,
                                                   @Valid @RequestBody UpdateTaskStatusRequest request) {
        return Result.success(taskService.updateStatus(taskId, request.status()));
    }
}
