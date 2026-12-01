package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Read-only queries on {@code invoices} and {@code compliance_findings}. Always scoped to a tenant. */
public interface InvoiceReadRepository {

    List<InvoiceSummary> find(String tenantId, InvoiceFilter filter);

    Optional<InvoiceSummary> findById(String tenantId, String documentId);

    List<Finding> findings(String tenantId, String documentId);

    List<SpendBucket> spendByMonth(String tenantId, LocalDate from, LocalDate to);

    List<SpendBucket> spendBySupplier(String tenantId, LocalDate from, LocalDate to, int limit);
}
