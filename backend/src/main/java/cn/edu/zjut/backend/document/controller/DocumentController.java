package cn.edu.zjut.backend.document.controller;

import cn.edu.zjut.backend.common.PageResult;
import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.document.dto.DocumentDetailResponse;
import cn.edu.zjut.backend.document.dto.DocumentDownload;
import cn.edu.zjut.backend.document.dto.DocumentListItemResponse;
import cn.edu.zjut.backend.document.dto.DocumentPreviewResponse;
import cn.edu.zjut.backend.document.dto.UploadDocumentResponse;
import cn.edu.zjut.backend.document.service.DocumentAssetService;
import cn.edu.zjut.backend.document.service.DocumentUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentUploadService documentUploadService;
    private final DocumentVersionService documentVersionService;
    private final DocumentAssetService documentAssetService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<UploadDocumentResponse> upload(@RequestParam("file") MultipartFile file,
                                                 @RequestParam(defaultValue = "SOURCE") String fileCategory,
                                                 @RequestParam(defaultValue = "NEW_DOCUMENT") String uploadMode,
                                                 @RequestParam(required = false) Long targetDocumentId) {
        return Result.success(documentUploadService.upload(file, fileCategory, uploadMode, targetDocumentId));
    }

    @GetMapping
    public Result<PageResult<DocumentListItemResponse>> listDocuments(
            @RequestParam(required = false) String fileCategory,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        return Result.success(documentAssetService.listDocuments(fileCategory, keyword, pageNo, pageSize));
    }

    @GetMapping("/{documentId}")
    public Result<DocumentDetailResponse> getDocument(@PathVariable Long documentId) {
        return Result.success(documentAssetService.getDocumentDetail(documentId));
    }

    @GetMapping("/{documentId}/versions")
    public Result<List<DocumentVersionResponse>> listVersions(@PathVariable Long documentId) {
        return Result.success(documentVersionService.listVersions(
                UserContextHolder.getRequired().deptId(), documentId));
    }

    @GetMapping("/{documentId}/preview")
    public Result<DocumentPreviewResponse> preview(@PathVariable Long documentId,
                                                   @RequestParam(required = false) Long versionId) {
        return Result.success(documentAssetService.preview(documentId, versionId));
    }

    @GetMapping("/{documentId}/download")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable Long documentId,
                                                          @RequestParam(required = false) Long versionId) {
        DocumentDownload download = documentAssetService.prepareDownload(documentId, versionId);
        ContentDisposition contentDisposition = ContentDisposition.attachment()
                .filename(download.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.contentLength())
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .body(outputStream -> {
                    try (InputStream inputStream = download.inputStream()) {
                        inputStream.transferTo(outputStream);
                    }
                });
    }
}
