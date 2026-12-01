package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.port.in.AuditUseCase;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.audit.AuditRecord;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only AI audit trail: who asked what (hash), which model, tokens, latency, guardrail outcome. */
@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Audit")
class AuditController {

    private final AuditUseCase audit;
    private final UploadProperties upload;

    AuditController(AuditUseCase audit, UploadProperties upload) {
        this.audit = audit;
        this.upload = upload;
    }

    @Operation(summary = "Recent AI calls of the tenant, newest first")
    @GetMapping
    List<AuditRecord> recent(@RequestParam(defaultValue = "50") int limit) {
        return audit.recent(upload.defaultTenant(), limit);
    }
}
