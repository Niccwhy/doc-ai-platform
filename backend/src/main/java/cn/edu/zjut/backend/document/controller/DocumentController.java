package cn.edu.zjut.backend.document.controller;

import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.document.dto.UploadDocumentResponse;
import cn.edu.zjut.backend.document.service.DocumentUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import cn.edu.zjut.backend.document.dto.DocumentVersionResponse;
import cn.edu.zjut.backend.document.service.DocumentVersionService;
import cn.edu.zjut.backend.security.UserContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentUploadService documentUploadService;
    private final DocumentVersionService documentVersionService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<UploadDocumentResponse> upload(@RequestParam("file") MultipartFile file,
                                                 @RequestParam(defaultValue = "SOURCE") String fileCategory,
                                                 @RequestParam(defaultValue = "NEW_DOCUMENT") String uploadMode,
                                                 @RequestParam(required = false) Long targetDocumentId) {
        return Result.success(documentUploadService.upload(file, fileCategory, uploadMode, targetDocumentId));
    }

    @GetMapping("/{documentId}/versions")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<java.util.List<DocumentVersionResponse>> listVersions(@PathVariable Long documentId) {
        return Result.success(documentVersionService.listVersions(
                UserContextHolder.getRequired().deptId(), documentId));
    }
}
