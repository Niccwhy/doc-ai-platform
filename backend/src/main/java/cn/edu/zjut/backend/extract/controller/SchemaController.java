package cn.edu.zjut.backend.extract.controller;

import cn.edu.zjut.backend.common.Result;
import cn.edu.zjut.backend.extract.dto.SchemaDetailResponse;
import cn.edu.zjut.backend.extract.dto.SchemaRequest;
import cn.edu.zjut.backend.extract.dto.SchemaSummaryResponse;
import cn.edu.zjut.backend.extract.service.SchemaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/schemas")
@RequiredArgsConstructor
public class SchemaController {

    private final SchemaService schemaService;

    @GetMapping
    public Result<List<SchemaSummaryResponse>> listSchemas() {
        return Result.success(schemaService.listSchemas());
    }

    @GetMapping("/{schemaId}")
    public Result<SchemaDetailResponse> getSchema(@PathVariable Long schemaId) {
        return Result.success(schemaService.getSchema(schemaId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<SchemaDetailResponse> createSchema(@Valid @RequestBody SchemaRequest request) {
        return Result.success(schemaService.createSchema(request));
    }

    @PutMapping("/{schemaId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<SchemaDetailResponse> updateSchema(@PathVariable Long schemaId,
                                                     @Valid @RequestBody SchemaRequest request) {
        return Result.success(schemaService.updateSchema(schemaId, request));
    }

    @DeleteMapping("/{schemaId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Result<Void> deleteSchema(@PathVariable Long schemaId) {
        schemaService.deleteSchema(schemaId);
        return Result.success();
    }
}
