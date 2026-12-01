package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.util.List;
import java.util.Optional;

/** Persists extracted invoices and their findings. Must be idempotent per document. */
public interface InvoiceStore {

    /**
     * Saves (or replaces) the invoice of a document together with its findings.
     *
     * @return the invoice id
     */
    String save(String tenantId, String documentId, Invoice invoice, List<ComplianceFinding> findings);

    /** Reads the invoice of a document back, with its findings (P3 indexing). */
    Optional<StoredInvoice> find(String documentId);
}
