package com.auditflow.api.application;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.application.port.out.InvoiceReadRepository;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.auditflow.api.domain.invoice.VatCheck;
import com.auditflow.common.tax.ItalianTaxIds;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Read side for invoices. Used by REST controllers and by the agent tools, so a model can only see
 * what a user could see through the API: always one tenant, bounded result sizes, read-only.
 */
public class InvoiceQueryService implements QueryInvoicesUseCase {

    /** Aggregations default to the last 12 months when no range is given. */
    static final int DEFAULT_MONTHS = 12;

    private final InvoiceReadRepository repository;
    private final Clock clock;

    public InvoiceQueryService(InvoiceReadRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public List<InvoiceSummary> find(String tenantId, InvoiceFilter filter) {
        return repository.find(tenantId, filter);
    }

    @Override
    public List<Finding> findings(String tenantId, String documentIdOrNumber) {
        if (documentIdOrNumber == null || documentIdOrNumber.isBlank()) {
            throw new IllegalArgumentException("invoice id or number is required");
        }
        String key = documentIdOrNumber.strip();
        String documentId = repository
                .findById(tenantId, key)
                .or(() -> repository.find(tenantId, new InvoiceFilter(null, null, null, key, 1)).stream()
                        .findFirst())
                .map(InvoiceSummary::documentId)
                .orElseThrow(() -> new InvoiceNotFoundException(key));
        return repository.findings(tenantId, documentId);
    }

    @Override
    public List<SpendBucket> spendByMonth(String tenantId, LocalDate from, LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(clock) : to;
        LocalDate start = from == null ? end.minusMonths(DEFAULT_MONTHS).withDayOfMonth(1) : from;
        checkRange(start, end);
        return repository.spendByMonth(tenantId, start, end);
    }

    @Override
    public List<SpendBucket> topSuppliers(String tenantId, LocalDate from, LocalDate to, int limit) {
        LocalDate end = to == null ? LocalDate.now(clock) : to;
        LocalDate start = from == null ? end.minusMonths(DEFAULT_MONTHS).withDayOfMonth(1) : from;
        checkRange(start, end);
        return repository.spendBySupplier(tenantId, start, end, Math.clamp(limit, 1, 20));
    }

    @Override
    public VatCheck checkVatNumber(String vatNumber) {
        if (vatNumber == null || vatNumber.isBlank()) {
            throw new IllegalArgumentException("vatNumber is required");
        }
        String v = vatNumber.replaceAll("[\\s.-]", "").toUpperCase(Locale.ROOT);
        String country = "IT";
        if (v.length() > 2 && Character.isLetter(v.charAt(0)) && Character.isLetter(v.charAt(1))) {
            country = v.substring(0, 2);
            v = v.substring(2);
        }
        if (!"IT".equals(country)) {
            return new VatCheck(v, country, false, "Only Italian VAT numbers can be checked offline; use VIES for EU");
        }
        if (!v.matches("\\d{11}")) {
            return new VatCheck(v, country, false, "A partita IVA has exactly 11 digits");
        }
        return ItalianTaxIds.isValidPartitaIva(v)
                ? new VatCheck(v, country, true, "Format and check digit are valid")
                : new VatCheck(v, country, false, "Check digit does not match");
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be after to");
        }
        if (from.plusYears(5).isBefore(to)) {
            throw new IllegalArgumentException("range must be at most 5 years");
        }
    }
}
