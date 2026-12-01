package com.auditflow.api.application;

import com.auditflow.api.application.port.in.AuditUseCase;
import com.auditflow.api.application.port.out.AuditLog;
import com.auditflow.api.domain.audit.AuditRecord;
import java.util.List;

/** Audit trail read/write side; the write side is fed by the {@code ai.audit.events} consumer. */
public class AuditService implements AuditUseCase {

    public static final int MAX_LIMIT = 200;

    private final AuditLog log;

    public AuditService(AuditLog log) {
        this.log = log;
    }

    @Override
    public void store(AuditRecord record) {
        log.save(record);
    }

    @Override
    public List<AuditRecord> recent(String tenantId, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        return log.recent(tenantId, limit);
    }
}
