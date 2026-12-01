package com.auditflow.api.domain.invoice;

import java.math.BigDecimal;

/**
 * Aggregated spend for one group (a month or a supplier).
 *
 * @param key group key: {@code YYYY-MM} or supplier name
 * @param currency currency of the amounts (one bucket per currency)
 * @param invoices number of invoices
 * @param totalNet sum of taxable amounts
 * @param totalVat sum of VAT
 * @param totalGross sum of amounts due
 */
public record SpendBucket(
        String key, String currency, long invoices, BigDecimal totalNet, BigDecimal totalVat, BigDecimal totalGross) {}
