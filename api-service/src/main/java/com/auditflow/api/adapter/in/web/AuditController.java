package com.auditflow.api.adapter.in.web;

import com.auditflow.api.adapter.in.web.tenant.CurrentTenant;
import com.auditflow.api.application.port.in.AuditUseCase;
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

    AuditController(AuditUseCase audit) {
        this.audit = audit;
    }

    @Operation(summary = "Recent AI calls of the tenant, newest first")
    @GetMapping
    List<AuditRecord> recent(@CurrentTenant String tenantId, @RequestParam(defaultValue = "50") int limit) {
        return audit.recent(tenantId, limit);
    }
}
