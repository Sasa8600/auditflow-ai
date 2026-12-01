package com.auditflow.worker.domain.invoice;

import java.util.List;

/**
 * An invoice as read back from the store, together with its compliance findings.
 *
 * @param invoice the invoice
 * @param findings its findings, possibly empty
 */
public record StoredInvoice(Invoice invoice, List<ComplianceFinding> findings) {

    public StoredInvoice {
        findings = findings == null ? List.of() : List.copyOf(findings);
    }
}
