package cn.edu.zjut.backend.document.controller;

import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.document.dto.TagRequest;
import cn.edu.zjut.backend.document.dto.TagResponse;
import cn.edu.zjut.backend.document.service.TagService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
public class TagController {

    private final TagService tagService;

    @GetMapping("/tags")
    public Result<List<TagResponse>> listTags() {
        return Result.success(tagService.listTags());
    }

    @PostMapping("/tags")
    public Result<TagResponse> createTag(@Valid @RequestBody TagRequest request) {
        return Result.success(tagService.createTag(request.tagName()));
    }

    @PatchMapping("/tags/{tagId}")
    public Result<TagResponse> renameTag(@PathVariable Long tagId,
                                         @Valid @RequestBody TagRequest request) {
        return Result.success(tagService.renameTag(tagId, request.tagName()));
    }

    @DeleteMapping("/tags/{tagId}")
    public Result<Void> deleteTag(@PathVariable Long tagId) {
        tagService.deleteTag(tagId);
        return Result.success();
    }

    @GetMapping("/documents/{documentId}/tags")
    public Result<List<TagResponse>> listDocumentTags(@PathVariable Long documentId) {
        return Result.success(tagService.listDocumentTags(documentId));
    }

    @PostMapping("/documents/{documentId}/tags/{tagId}")
    public Result<Void> addDocumentTag(@PathVariable Long documentId, @PathVariable Long tagId) {
        tagService.addDocumentTag(documentId, tagId);
        return Result.success();
    }

    @DeleteMapping("/documents/{documentId}/tags/{tagId}")
    public Result<Void> removeDocumentTag(@PathVariable Long documentId, @PathVariable Long tagId) {
        tagService.removeDocumentTag(documentId, tagId);
        return Result.success();
    }
}
