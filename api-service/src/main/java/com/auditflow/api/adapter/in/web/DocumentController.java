package com.auditflow.api.adapter.in.web;

import com.auditflow.api.adapter.in.web.tenant.CurrentTenant;
import com.auditflow.api.application.port.in.GetDocumentUseCase;
import com.auditflow.api.application.port.in.UploadDocumentCommand;
import com.auditflow.api.application.port.in.UploadDocumentUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Document upload and status. See docs/api.md. */
@Validated
@RestController
@RequestMapping("/api/v1/documents")
@Tag(name = "Documents")
class DocumentController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final UploadDocumentUseCase upload;
    private final GetDocumentUseCase get;

    DocumentController(UploadDocumentUseCase upload, GetDocumentUseCase get) {
        this.upload = upload;
        this.get = get;
    }

    @Operation(summary = "Upload a document (FatturaPA XML, PDF or image); processing continues asynchronously")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<UploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) @Size(max = 128) String idempotencyKey,
            @CurrentTenant String tenantId) {
        var command = new UploadDocumentCommand(
                tenantId,
                file.getOriginalFilename(),
                file.getContentType(),
                bytes(file),
                idempotencyKey,
                MDC.get(CorrelationIdFilter.MDC_KEY));
        var result = upload.upload(command);
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/documents/" + result.documentId()))
                .body(UploadResponse.from(result));
    }

    @Operation(summary = "Get document status and metadata")
    @GetMapping("/{id}")
    DocumentResponse get(@PathVariable String id, @CurrentTenant String tenantId) {
        return DocumentResponse.from(get.get(tenantId, id));
    }

    private static byte[] bytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read upload", e);
        }
    }
}
