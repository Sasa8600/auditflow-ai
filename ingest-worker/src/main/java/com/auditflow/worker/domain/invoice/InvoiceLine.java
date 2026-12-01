package com.auditflow.worker.domain.invoice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * One invoice line ({@code DettaglioLinee}).
 *
 * @param lineNumber 1-based line number
 * @param description what was sold
 * @param quantity quantity, may be {@code null} for lump-sum lines
 * @param unitPrice unit price
 * @param netAmount line total without VAT ({@code PrezzoTotale})
 * @param vatRate VAT rate in percent, e.g. {@code 22.00}
 */
public record InvoiceLine(
        int lineNumber,
        @NotBlank String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        @NotNull BigDecimal netAmount,
        @NotNull @PositiveOrZero BigDecimal vatRate) {}
