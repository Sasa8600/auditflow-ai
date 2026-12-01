package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.audit.AuditRecord;

/**
 * Emits audit records ({@code ai.audit.events}). Fire-and-forget: an audit failure is logged and
 * never fails the user's request.
 */
public interface AuditTrail {

    void record(AuditRecord record);
}
