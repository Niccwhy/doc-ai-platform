package cn.edu.zjut.backend.editable.controller;

import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.editable.dto.EditEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.EditableDocResponse;
import cn.edu.zjut.backend.editable.dto.EditableVersionResponse;
import cn.edu.zjut.backend.editable.dto.GenerateEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.RerunEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.RollbackEditableDocRequest;
import cn.edu.zjut.backend.editable.dto.SaveEditableDocRequest;
import cn.edu.zjut.backend.editable.service.EditableDocService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks/{taskId}/editable-doc")
@RequiredArgsConstructor
public class EditableDocController {

    private final EditableDocService editableDocService;

    @PostMapping("/generate")
    public Result<EditableDocResponse> generate(@PathVariable Long taskId,
                                                @Valid @RequestBody GenerateEditableDocRequest request) {
        return Result.success(editableDocService.generate(taskId, request));
    }

    @GetMapping
    public Result<EditableDocResponse> get(@PathVariable Long taskId) {
        return Result.success(editableDocService.get(taskId));
    }

    @GetMapping("/versions")
    public Result<List<EditableVersionResponse>> listVersions(@PathVariable Long taskId) {
        return Result.success(editableDocService.listVersions(taskId));
    }

    @PostMapping("/edit")
    public Result<EditableDocResponse> edit(@PathVariable Long taskId,
                                            @Valid @RequestBody EditEditableDocRequest request) {
        return Result.success(editableDocService.edit(taskId, request));
    }

    @PutMapping
    public Result<EditableDocResponse> saveManual(@PathVariable Long taskId,
                                                  @Valid @RequestBody SaveEditableDocRequest request) {
        return Result.success(editableDocService.saveManual(taskId, request));
    }

    @PostMapping("/rollback")
    public Result<EditableDocResponse> rollback(@PathVariable Long taskId,
                                                @Valid @RequestBody RollbackEditableDocRequest request) {
        return Result.success(editableDocService.rollback(taskId, request));
    }

    @PostMapping("/rerun")
    public Result<EditableDocResponse> rerun(@PathVariable Long taskId,
                                             @Valid @RequestBody RerunEditableDocRequest request) {
        return Result.success(editableDocService.rerun(taskId, request));
    }

    @PostMapping("/complete")
    public Result<EditableDocResponse> complete(@PathVariable Long taskId) {
        return Result.success(editableDocService.complete(taskId));
    }
}
