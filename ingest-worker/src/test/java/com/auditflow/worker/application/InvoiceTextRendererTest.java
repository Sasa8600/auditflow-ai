package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.Severity;
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class InvoiceTextRendererTest {

    static Invoice invoice() {
        return new Invoice(
                "2026/0042",
                "TD01",
                LocalDate.of(2026, 11, 3),
                "EUR",
                new Party("Rossi Forniture S.r.l.", "01234567897", null, "IT"),
                new Party("Bianchi S.p.A.", null, "RSSMRA80A01H501U", "IT"),
                List.of(new InvoiceLine(
                        1,
                        "Consulenza IT",
                        new BigDecimal("2"),
                        new BigDecimal("400.00"),
                        new BigDecimal("800.00"),
                        new BigDecimal("22.00"))),
                new BigDecimal("800.00"),
                new BigDecimal("176.00"),
                new BigDecimal("976.00"),
                ExtractionSource.FATTURAPA_XML,
                1.0);
    }

    @Test
    void rendersLabelledFactsLinesFindingsAndRawText() {
        var stored = new StoredInvoice(
                invoice(),
                List.of(new ComplianceFinding("VAT_TOTAL_MISMATCH", Severity.HIGH, "totalVat", "VAT differs")));

        String text = new InvoiceTextRenderer(10).render("fattura.pdf", stored, "Pagamento a 30 giorni fine mese");

        assertThat(text)
                .startsWith("Invoice 2026/0042 (file fattura.pdf)")
                .contains("Issue date: 2026-11-03")
                .contains("Supplier: Rossi Forniture S.r.l., VAT number (P.IVA) 01234567897, IT")
                .contains("Customer: Bianchi S.p.A., tax code (CF) RSSMRA80A01H501U, IT")
                .contains("Total gross: 976.00")
                .contains("- Line 1: Consulenza IT, quantity 2, unit price 400.00, net 800.00, VAT 22.00%")
                .contains("- [HIGH] VAT_TOTAL_MISMATCH on totalVat: VAT differs")
                .contains("Document text:\nPagamento ")
                .doesNotContain("30 giorni"); // cut at maxRawTextChars
    }

    @Test
    void skipsEmptySections() {
        String text = new InvoiceTextRenderer(100).render(null, new StoredInvoice(invoice(), null), " ");

        assertThat(text)
                .contains("(file unknown)")
                .doesNotContain("Compliance findings")
                .doesNotContain("Document text");
    }

    @Test
    void metadataHasCitationFieldsAndSkipsBlanks() {
        var metadata = InvoiceTextRenderer.metadata("fattura.xml", null, invoice());

        assertThat(metadata)
                .containsEntry("fileName", "fattura.xml")
                .containsEntry("docType", "INVOICE")
                .containsEntry("invoiceNumber", "2026/0042")
                .containsEntry("issueDate", "2026-11-03")
                .containsEntry("supplierName", "Rossi Forniture S.r.l.")
                .containsEntry("supplierVat", "01234567897")
                .doesNotContainKey("contentType");
    }
}
