package com.auditflow.api.domain.invoice;

import java.time.LocalDate;

/**
 * Invoice search criteria; {@code null} fields are not filtered.
 *
 * @param from issue date from (inclusive)
 * @param to issue date to (inclusive)
 * @param supplier supplier name (case-insensitive, contains) or exact VAT number
 * @param invoiceNumber exact invoice number
 * @param limit maximum results (1..100)
 */
public record InvoiceFilter(LocalDate from, LocalDate to, String supplier, String invoiceNumber, int limit) {

    public static final int MAX_LIMIT = 100;

    public InvoiceFilter {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be after to");
        }
    }
}
