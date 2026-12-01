package com.auditflow.worker.adapter.out.fatturapa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FatturaPaXmlExtractorTest {

    static final String SAMPLE = "/invoices/IT01234567897_FPR01.xml";

    private final FatturaPaXmlExtractor extractor = new FatturaPaXmlExtractor();

    @Test
    void parsesHeaderPartiesLinesAndTotals() throws IOException {
        Invoice invoice = extractor.extract(doc("application/xml", sample()));

        assertThat(invoice.invoiceNumber()).isEqualTo("2026/0042");
        assertThat(invoice.documentType()).isEqualTo("TD01");
        assertThat(invoice.issueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(invoice.currency()).isEqualTo("EUR");
        assertThat(invoice.supplier().name()).isEqualTo("Studio Rossi S.r.l.");
        assertThat(invoice.supplier().vatNumber()).isEqualTo("01234567897");
        assertThat(invoice.supplier().taxCode()).isEqualTo("01234567897");
        assertThat(invoice.supplier().country()).isEqualTo("IT");
        assertThat(invoice.customer().name()).isEqualTo("Bianchi Logistica S.p.A.");
        assertThat(invoice.lines()).hasSize(2);
        assertThat(invoice.lines().get(0).description()).isEqualTo("Consulenza contabile (ore)");
        assertThat(invoice.lines().get(0).quantity()).isEqualByComparingTo("10");
        assertThat(invoice.lines().get(1).vatRate()).isEqualByComparingTo("4");
        assertThat(invoice.totalNet()).isEqualByComparingTo("850.00");
        assertThat(invoice.totalVat()).isEqualByComparingTo("178.00");
        assertThat(invoice.totalGross()).isEqualByComparingTo("1028.00");
        assertThat(invoice.source()).isEqualTo(ExtractionSource.FATTURAPA_XML);
        assertThat(invoice.confidence()).isEqualTo(1.0);
    }

    @Test
    void computesGrossWhenTotalIsMissingAndReadsPersonName() throws IOException {
        String xml = sample().replace("<ImportoTotaleDocumento>1028.00</ImportoTotaleDocumento>", "")
                .replace(
                        "<Denominazione>Bianchi Logistica S.p.A.</Denominazione>",
                        "<Nome>Mario</Nome><Cognome>Bianchi</Cognome>");

        Invoice invoice = extractor.extract(doc("text/xml", xml));

        assertThat(invoice.totalGross()).isEqualByComparingTo(new BigDecimal("1028.00"));
        assertThat(invoice.customer().name()).isEqualTo("Mario Bianchi");
    }

    @ParameterizedTest
    @CsvSource({
        "application/xml, a.bin, true",
        "text/xml; charset=UTF-8, a.bin, true",
        "application/octet-stream, IT01234567897_FPR01.XML, true",
        "application/pdf, a.pdf, false",
        ", , false"
    })
    void supportsXmlByTypeOrExtension(String contentType, String fileName, boolean expected) {
        assertThat(extractor.supports(new RawDocument("d", fileName, contentType, new byte[0])))
                .isEqualTo(expected);
    }

    @Test
    void rejectsXxe() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<FatturaElettronica>&e;</FatturaElettronica>";

        assertThatThrownBy(() -> extractor.extract(doc("application/xml", xml)))
                .isInstanceOf(InvoiceExtractionException.class)
                .hasMessageContaining("malformed XML");
    }

    @Test
    void rejectsOtherXml() {
        assertThatThrownBy(() -> extractor.extract(doc("application/xml", "<Order/>")))
                .isInstanceOf(InvoiceExtractionException.class)
                .hasMessageContaining("expected <FatturaElettronica>");
    }

    @Test
    void rejectsMissingMandatoryField() throws IOException {
        String xml = sample().replace("<Numero>2026/0042</Numero>", "");

        assertThatThrownBy(() -> extractor.extract(doc("application/xml", xml)))
                .isInstanceOf(InvoiceExtractionException.class)
                .hasMessageContaining("missing <Numero>");
    }

    @Test
    void rejectsBadNumbersAndDates() throws IOException {
        assertThatThrownBy(() -> extractor.extract(doc("application/xml", sample().replace("176.00", "abc"))))
                .isInstanceOf(InvoiceExtractionException.class)
                .hasMessageContaining("<Imposta> is not a number");
        assertThatThrownBy(
                        () -> extractor.extract(doc("application/xml", sample().replace("2026-11-15", "15/11/2026"))))
                .isInstanceOf(InvoiceExtractionException.class)
                .hasMessageContaining("not an ISO date");
    }

    static String sample() throws IOException {
        try (InputStream in = FatturaPaXmlExtractorTest.class.getResourceAsStream(SAMPLE)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static RawDocument doc(String contentType, String xml) {
        return new RawDocument("doc-1", "invoice.xml", contentType, xml.getBytes(StandardCharsets.UTF_8));
    }
}
