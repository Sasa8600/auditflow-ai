package com.auditflow.api.domain.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Read model of an extracted invoice (written by ingest-worker into {@code invoices}).
 *
 * @param documentId document id (= invoice id)
 * @param invoiceNumber supplier's invoice number
 * @param issueDate issue date
 * @param supplierName supplier name
 * @param supplierVat supplier VAT number (partita IVA), may be {@code null}
 * @param customerName customer name, may be {@code null}
 * @param currency ISO 4217 code
 * @param totalNet taxable amount
 * @param totalVat VAT amount
 * @param totalGross amount due
 * @param source how it was extracted
 * @param confidence extraction confidence 0..1
 */
public record InvoiceSummary(
        String documentId,
        String invoiceNumber,
        LocalDate issueDate,
        String supplierName,
        String supplierVat,
        String customerName,
        String currency,
        BigDecimal totalNet,
        BigDecimal totalVat,
        BigDecimal totalGross,
        String source,
        double confidence) {}
