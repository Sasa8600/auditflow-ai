package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.auditflow.api.domain.invoice.VatCheck;
import java.time.LocalDate;
import java.util.List;

/** Invoice queries shared by the REST API and the agents' tools. */
public interface QueryInvoicesUseCase {

    List<InvoiceSummary> find(String tenantId, InvoiceFilter filter);

    /** Findings of one invoice, by document id or invoice number. */
    List<Finding> findings(String tenantId, String documentIdOrNumber);

    List<SpendBucket> spendByMonth(String tenantId, LocalDate from, LocalDate to);

    List<SpendBucket> topSuppliers(String tenantId, LocalDate from, LocalDate to, int limit);

    VatCheck checkVatNumber(String vatNumber);
}
