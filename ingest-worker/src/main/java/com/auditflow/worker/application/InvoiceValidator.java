package com.auditflow.worker.application;

import com.auditflow.common.tax.ItalianTaxIds;
import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.Severity;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Validates an extracted invoice in two layers: Bean Validation for shape (required fields,
 * formats) and business rules for content (totals add up, Italian VAT rates, tax-id check digits,
 * dates). Problems become {@link ComplianceFinding}s instead of exceptions: an invoice with a wrong
 * total is still an invoice, and the finding is what the user needs to see.
 */
public class InvoiceValidator {

    /** Standard Italian VAT rates in percent (ordinary, reduced, super-reduced, exempt). */
    static final Set<BigDecimal> ITALIAN_VAT_RATES = Set.of(
            new BigDecimal("22"), new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("4"), BigDecimal.ZERO);

    /** Rounding tolerance for sums (cents per VAT group add up). */
    static final BigDecimal TOLERANCE = new BigDecimal("0.05");

    /** Confidence penalty per finding; HIGH findings cost more. */
    static final double WARN_PENALTY = 0.05;

    static final double HIGH_PENALTY = 0.2;

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final Validator validator;
    private final Clock clock;

    public InvoiceValidator(Validator validator, Clock clock) {
        this.validator = validator;
        this.clock = clock;
    }

    /** Returns all findings, most severe first. Never throws for invalid content. */
    public List<ComplianceFinding> validate(Invoice invoice) {
        List<ComplianceFinding> findings = new ArrayList<>();
        for (ConstraintViolation<Invoice> v : validator.validate(invoice)) {
            findings.add(new ComplianceFinding(
                    "SCHEMA_"
                            + v.getConstraintDescriptor()
                                    .getAnnotation()
                                    .annotationType()
                                    .getSimpleName()
                                    .toUpperCase(Locale.ROOT),
                    Severity.HIGH,
                    v.getPropertyPath().toString(),
                    v.getPropertyPath() + " " + v.getMessage()));
        }
        if (findings.isEmpty()) {
            // Business rules assume the shape is right (no null totals).
            checkTotals(invoice, findings);
            checkVatRates(invoice, findings);
            checkParty("supplier", invoice.supplier(), findings);
            checkParty("customer", invoice.customer(), findings);
            checkDate(invoice, findings);
        }
        findings.sort(Comparator.comparing(ComplianceFinding::severity).reversed());
        return List.copyOf(findings);
    }

    /** Lowers the extractor's confidence for each finding; deterministic sources stay high. */
    public static double adjustConfidence(double confidence, List<ComplianceFinding> findings) {
        double penalty = 0;
        for (ComplianceFinding f : findings) {
            penalty += switch (f.severity()) {
                case HIGH -> HIGH_PENALTY;
                case WARN -> WARN_PENALTY;
                case INFO -> 0;
            };
        }
        return Math.max(0, Math.min(1, confidence - penalty));
    }

    private static void checkTotals(Invoice invoice, List<ComplianceFinding> findings) {
        BigDecimal linesNet = BigDecimal.ZERO;
        BigDecimal linesVat = BigDecimal.ZERO;
        for (InvoiceLine line : invoice.lines()) {
            linesNet = linesNet.add(line.netAmount());
            linesVat = linesVat.add(line.netAmount().multiply(line.vatRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP));
        }
        if (differs(linesNet, invoice.totalNet())) {
            findings.add(new ComplianceFinding(
                    "NET_TOTAL_MISMATCH",
                    Severity.HIGH,
                    "totalNet",
                    "Sum of line amounts " + linesNet + " differs from taxable total " + invoice.totalNet()));
        }
        if (differs(linesVat, invoice.totalVat())) {
            findings.add(new ComplianceFinding(
                    "VAT_TOTAL_MISMATCH",
                    Severity.HIGH,
                    "totalVat",
                    "VAT computed from lines " + linesVat + " differs from VAT total " + invoice.totalVat()));
        }
        BigDecimal expectedGross = invoice.totalNet().add(invoice.totalVat());
        if (differs(expectedGross, invoice.totalGross())) {
            // Withholding tax (ritenuta) or stamp duty can explain a difference: warn, do not fail.
            findings.add(new ComplianceFinding(
                    "GROSS_TOTAL_MISMATCH",
                    Severity.WARN,
                    "totalGross",
                    "Net + VAT = " + expectedGross + " but amount due is " + invoice.totalGross()
                            + " (withholding tax or stamp duty?)"));
        }
    }

    private static void checkVatRates(Invoice invoice, List<ComplianceFinding> findings) {
        if (!isItalian(invoice.supplier())) {
            return;
        }
        for (InvoiceLine line : invoice.lines()) {
            boolean standard = ITALIAN_VAT_RATES.stream().anyMatch(rate -> rate.compareTo(line.vatRate()) == 0);
            if (!standard) {
                findings.add(new ComplianceFinding(
                        "VAT_RATE_NOT_STANDARD",
                        Severity.WARN,
                        "lines[" + line.lineNumber() + "].vatRate",
                        "VAT rate " + line.vatRate().stripTrailingZeros().toPlainString()
                                + "% is not an Italian rate (22, 10, 5, 4, 0)"));
            }
        }
    }

    private static void checkParty(String role, Party party, List<ComplianceFinding> findings) {
        if (party == null) {
            if ("customer".equals(role)) {
                findings.add(new ComplianceFinding("CUSTOMER_MISSING", Severity.INFO, role, "No customer on invoice"));
            }
            return;
        }
        if (party.vatNumber() == null && party.taxCode() == null) {
            findings.add(new ComplianceFinding(
                    "TAX_ID_MISSING", Severity.WARN, role, role + " has neither VAT number nor tax code"));
        }
        if (isItalian(party) && party.vatNumber() != null && !ItalianTaxIds.isValidPartitaIva(party.vatNumber())) {
            findings.add(new ComplianceFinding(
                    "VAT_NUMBER_INVALID",
                    Severity.HIGH,
                    role + ".vatNumber",
                    "Partita IVA " + party.vatNumber() + " fails the check digit"));
        }
        if (party.taxCode() != null && !ItalianTaxIds.isValidCodiceFiscale(party.taxCode())) {
            findings.add(new ComplianceFinding(
                    "TAX_CODE_INVALID",
                    Severity.WARN,
                    role + ".taxCode",
                    "Codice fiscale " + party.taxCode() + " is not valid"));
        }
    }

    private void checkDate(Invoice invoice, List<ComplianceFinding> findings) {
        if (invoice.issueDate().isAfter(LocalDate.now(clock))) {
            findings.add(new ComplianceFinding(
                    "ISSUE_DATE_IN_FUTURE",
                    Severity.WARN,
                    "issueDate",
                    "Issue date " + invoice.issueDate() + " is in the future"));
        }
    }

    private static boolean isItalian(Party party) {
        return party != null && (party.country() == null || "IT".equals(party.country()));
    }

    private static boolean differs(BigDecimal a, BigDecimal b) {
        return a.subtract(b).abs().compareTo(TOLERANCE) > 0;
    }
}
