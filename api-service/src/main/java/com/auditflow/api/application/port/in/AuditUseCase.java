package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.audit.AuditRecord;
import java.util.List;

/** Stores audit events from Kafka and serves them to auditors. */
public interface AuditUseCase {

    void store(AuditRecord record);

    /** Newest first; {@code limit} 1..200. */
    List<AuditRecord> recent(String tenantId, int limit);
}
