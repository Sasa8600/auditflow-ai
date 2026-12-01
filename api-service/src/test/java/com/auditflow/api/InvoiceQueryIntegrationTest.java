package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Mongo queries and Decimal128 aggregations behind the invoice API and the agent tools. */
class InvoiceQueryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private QueryInvoicesUseCase invoices;

    @BeforeEach
    void seed() {
        mongo.dropCollection("invoices");
        mongo.dropCollection("compliance_findings");
        mongo.insert(
                List.of(
                        invoice("i-1", "t-q", "2026/0001", "2026-10-05", "Rossi Forniture", "100.10"),
                        invoice("i-2", "t-q", "2026/0002", "2026-10-20", "Verdi Logistica", "200.20"),
                        invoice("i-3", "t-q", "2026/0003", "2026-11-02", "Rossi Forniture", "300.30"),
                        invoice("i-x", "t-other", "2026/0001", "2026-11-02", "Rossi Forniture", "999.00")),
                "invoices");
        mongo.insert(
                new Document("_id", "i-3:0")
                        .append("tenantId", "t-q")
                        .append("documentId", "i-3")
                        .append("ruleId", "VAT_TOTAL_MISMATCH")
                        .append("severity", "HIGH"),
                "compliance_findings");
    }

    @Test
    void findsByTenantSupplierAndDate() {
        List<InvoiceSummary> rossi =
                invoices.find("t-q", new InvoiceFilter(LocalDate.of(2026, 10, 1), null, "rossi", null, 10));

        assertThat(rossi).extracting(InvoiceSummary::documentId).containsExactly("i-3", "i-1");
        assertThat(rossi.get(0).totalGross()).isEqualByComparingTo("300.30");
        assertThat(invoices.find("t-q", new InvoiceFilter(null, LocalDate.of(2026, 10, 31), null, null, 10)))
                .hasSize(2);
    }

    @Test
    void findingsByInvoiceNumberStayInTenant() {
        assertThat(invoices.findings("t-q", "2026/0003")).singleElement().satisfies(f -> {
            assertThat(f.ruleId()).isEqualTo("VAT_TOTAL_MISMATCH");
            assertThat(f.severity()).isEqualTo("HIGH");
        });
        assertThat(invoices.findings("t-other", "2026/0001")).isEmpty();
    }

    @Test
    void sumsExactlyPerMonthAndSupplier() {
        List<SpendBucket> months = invoices.spendByMonth("t-q", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        assertThat(months).extracting(SpendBucket::key).containsExactly("2026-10", "2026-11");
        assertThat(months.get(0).totalGross()).isEqualByComparingTo(new BigDecimal("300.30"));
        assertThat(months.get(0).invoices()).isEqualTo(2);

        List<SpendBucket> suppliers =
                invoices.topSuppliers("t-q", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 1);
        assertThat(suppliers).singleElement().satisfies(b -> {
            assertThat(b.key()).isEqualTo("Rossi Forniture");
            assertThat(b.totalGross()).isEqualByComparingTo("400.40");
        });
    }

    private static Document invoice(
            String id, String tenant, String number, String date, String supplier, String gross) {
        BigDecimal g = new BigDecimal(gross);
        return new Document("_id", id)
                .append("documentId", id)
                .append("tenantId", tenant)
                .append("invoiceNumber", number)
                .append(
                        "issueDate",
                        Date.from(LocalDate.parse(date)
                                .atStartOfDay(ZoneOffset.UTC)
                                .toInstant()))
                .append("currency", "EUR")
                .append("supplier", new Document("name", supplier).append("vatNumber", "01234567897"))
                .append("totalNet", new Decimal128(g))
                .append("totalVat", new Decimal128(BigDecimal.ZERO))
                .append("totalGross", new Decimal128(g))
                .append("source", "FATTURAPA_XML")
                .append("extractionConfidence", 1.0);
    }
}
