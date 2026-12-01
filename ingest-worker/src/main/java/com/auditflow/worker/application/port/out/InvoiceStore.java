package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.Invoice;
import java.util.List;

/** Persists extracted invoices and their findings. Must be idempotent per document. */
public interface InvoiceStore {

    /**
     * Saves (or replaces) the invoice of a document together with its findings.
     *
     * @return the invoice id
     */
    String save(String tenantId, String documentId, Invoice invoice, List<ComplianceFinding> findings);
}
