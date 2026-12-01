package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.Severity;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class InvoiceValidatorTest {

    static final Party SUPPLIER = new Party("Studio Rossi S.r.l.", "01234567897", "01234567897", "IT");
    static final Party CUSTOMER = new Party("Bianchi S.p.A.", "09876543217", null, "IT");

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    private final InvoiceValidator validator = new InvoiceValidator(
            FACTORY.getValidator(), Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    @Test
    void validInvoiceHasNoFindings() {
        assertThat(validator.validate(valid())).isEmpty();
    }

    @Test
    void reportsTotalsThatDoNotAddUp() {
        Invoice invoice = invoice(SUPPLIER, CUSTOMER, LocalDate.of(2026, 11, 15), "22", "900.00", "176.00", "1028.00");

        assertThat(ruleIds(validator.validate(invoice)))
                .containsExactlyInAnyOrder("NET_TOTAL_MISMATCH", "GROSS_TOTAL_MISMATCH");
    }

    @Test
    void reportsWrongVatAndNonStandardRate() {
        Invoice invoice = invoice(SUPPLIER, CUSTOMER, LocalDate.of(2026, 11, 15), "21", "800.00", "176.00", "976.00");

        List<ComplianceFinding> findings = validator.validate(invoice);

        assertThat(ruleIds(findings)).containsExactly("VAT_TOTAL_MISMATCH", "VAT_RATE_NOT_STANDARD");
        assertThat(findings.get(0).severity()).isEqualTo(Severity.HIGH);
        assertThat(findings.get(1).field()).isEqualTo("lines[1].vatRate");
    }

    @Test
    void reportsBadTaxIdsFutureDateAndMissingCustomer() {
        var supplier = new Party("X", "01234567890", "NOTACF", "IT");
        Invoice invoice = invoice(supplier, null, LocalDate.of(2027, 1, 1), "22", "800.00", "176.00", "976.00");

        assertThat(ruleIds(validator.validate(invoice)))
                .containsExactlyInAnyOrder(
                        "VAT_NUMBER_INVALID", "TAX_CODE_INVALID", "ISSUE_DATE_IN_FUTURE", "CUSTOMER_MISSING");
    }

    @Test
    void foreignSupplierSkipsItalianRules() {
        var supplier = new Party("ACME GmbH", "DE123456789", null, "DE");
        Invoice invoice = invoice(supplier, CUSTOMER, LocalDate.of(2026, 11, 15), "19", "800.00", "152.00", "952.00");

        assertThat(validator.validate(invoice)).isEmpty();
    }

    @Test
    void reportsMissingTaxIds() {
        var supplier = new Party("Anon", null, null, "IT");
        Invoice invoice = invoice(supplier, CUSTOMER, LocalDate.of(2026, 11, 15), "22", "800.00", "176.00", "976.00");

        assertThat(ruleIds(validator.validate(invoice))).containsExactly("TAX_ID_MISSING");
    }

    @Test
    void shapeViolationsSkipBusinessRules() {
        Invoice invoice = new Invoice(
                " ",
                null,
                null,
                "euro",
                SUPPLIER,
                CUSTOMER,
                List.of(),
                null,
                null,
                null,
                ExtractionSource.LLM_PDF,
                2.0);

        List<ComplianceFinding> findings = validator.validate(invoice);

        assertThat(findings).allMatch(f -> f.severity() == Severity.HIGH);
        assertThat(ruleIds(findings))
                .contains(
                        "SCHEMA_NOTBLANK", "SCHEMA_NOTNULL", "SCHEMA_PATTERN", "SCHEMA_NOTEMPTY", "SCHEMA_DECIMALMAX");
        assertThat(findings).extracting(ComplianceFinding::field).contains("invoiceNumber", "currency");
    }

    @Test
    void confidenceDropsPerFinding() {
        var high = new ComplianceFinding("A", Severity.HIGH, "f", "e");
        var warn = new ComplianceFinding("B", Severity.WARN, "f", "e");
        var info = new ComplianceFinding("C", Severity.INFO, "f", "e");

        assertThat(InvoiceValidator.adjustConfidence(0.9, List.of())).isEqualTo(0.9);
        assertThat(InvoiceValidator.adjustConfidence(0.9, List.of(high, warn, info)))
                .isCloseTo(0.65, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(InvoiceValidator.adjustConfidence(0.1, List.of(high))).isZero();
    }

    static Invoice valid() {
        return invoice(SUPPLIER, CUSTOMER, LocalDate.of(2026, 11, 15), "22", "800.00", "176.00", "976.00");
    }

    private static Invoice invoice(
            Party supplier, Party customer, LocalDate date, String rate, String net, String vat, String gross) {
        var line = new InvoiceLine(
                1,
                "Consulenza",
                new BigDecimal("10"),
                new BigDecimal("80"),
                new BigDecimal("800.00"),
                new BigDecimal(rate));
        return new Invoice(
                "2026/0042",
                "TD01",
                date,
                "EUR",
                supplier,
                customer,
                List.of(line),
                new BigDecimal(net),
                new BigDecimal(vat),
                new BigDecimal(gross),
                ExtractionSource.FATTURAPA_XML,
                1.0);
    }

    private static List<String> ruleIds(List<ComplianceFinding> findings) {
        return findings.stream().map(ComplianceFinding::ruleId).toList();
    }
}
