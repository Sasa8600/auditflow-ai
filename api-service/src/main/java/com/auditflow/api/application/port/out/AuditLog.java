package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.audit.AuditRecord;
import java.util.List;

/** Queryable store of audit records (Mongo {@code ai_audit_events}, 30-day TTL). */
public interface AuditLog {

    /** Idempotent on {@link AuditRecord#id()}: a redelivered event overwrites itself. */
    void save(AuditRecord record);

    /** Newest first. */
    List<AuditRecord> recent(String tenantId, int limit);
}
