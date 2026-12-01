package com.auditflow.worker.domain.invoice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * An invoice extracted from a document, independent of how it was extracted (see data-model.md).
 *
 * <p>Bean Validation annotations describe the shape every extractor must produce; business rules
 * (totals, VAT, tax ids) live in {@code InvoiceValidator}.
 *
 * @param invoiceNumber supplier's invoice number ({@code Numero})
 * @param documentType FatturaPA type, e.g. {@code TD01} (invoice), {@code TD04} (credit note)
 * @param issueDate issue date ({@code Data})
 * @param currency ISO 4217 code
 * @param supplier seller ({@code CedentePrestatore})
 * @param customer buyer ({@code CessionarioCommittente})
 * @param lines invoice lines ({@code DettaglioLinee})
 * @param totalNet taxable amount
 * @param totalVat VAT amount
 * @param totalGross amount due
 * @param source how the invoice was extracted
 * @param confidence 0..1; 1.0 for deterministic XML parsing
 */
public record Invoice(
        @NotBlank String invoiceNumber,
        String documentType,
        @NotNull LocalDate issueDate,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull @Valid Party supplier,
        @Valid Party customer,
        @NotEmpty List<@Valid InvoiceLine> lines,
        @NotNull BigDecimal totalNet,
        @NotNull BigDecimal totalVat,
        @NotNull BigDecimal totalGross,
        @NotNull ExtractionSource source,
        @DecimalMin("0.0") @DecimalMax("1.0") double confidence) {

    public Invoice {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /** Copy with a different confidence (validation can lower it). */
    public Invoice withConfidence(double newConfidence) {
        return new Invoice(
                invoiceNumber,
                documentType,
                issueDate,
                currency,
                supplier,
                customer,
                lines,
                totalNet,
                totalVat,
                totalGross,
                source,
                newConfidence);
    }
}
