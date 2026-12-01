package com.auditflow.api.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.InvoiceNotFoundException;
import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.auditflow.api.domain.invoice.VatCheck;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import(SecurityConfig.class)
@WebMvcTest(controllers = InvoiceController.class)
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class InvoiceControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private QueryInvoicesUseCase invoices;

    @Test
    void listsWithFilters() throws Exception {
        var filter = new InvoiceFilter(LocalDate.of(2026, 1, 1), null, "rossi", null, 20);
        when(invoices.find("t-default", filter))
                .thenReturn(List.of(new InvoiceSummary(
                        "doc-1",
                        "2026/0042",
                        LocalDate.of(2026, 11, 3),
                        "Rossi",
                        "01234567897",
                        null,
                        "EUR",
                        BigDecimal.TEN,
                        BigDecimal.ONE,
                        new BigDecimal("11"),
                        "FATTURAPA_XML",
                        1.0)));

        mvc.perform(get("/api/v1/invoices").param("from", "2026-01-01").param("supplier", "rossi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].invoiceNumber").value("2026/0042"))
                .andExpect(jsonPath("$[0].issueDate").value("2026-11-03"));
    }

    @Test
    void findingsSpendAndVatCheck() throws Exception {
        when(invoices.findings("t-default", "doc-1"))
                .thenReturn(List.of(new Finding("doc-1", "VAT_TOTAL_MISMATCH", "HIGH", "totalVat", "x")));
        when(invoices.spendByMonth("t-default", null, null))
                .thenReturn(
                        List.of(new SpendBucket("2026-11", "EUR", 2, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN)));
        when(invoices.topSuppliers("t-default", null, null, 5)).thenReturn(List.of());
        when(invoices.checkVatNumber("01234567897")).thenReturn(new VatCheck("01234567897", "IT", true, "ok"));

        mvc.perform(get("/api/v1/invoices/doc-1/findings"))
                .andExpect(jsonPath("$[0].severity").value("HIGH"));
        mvc.perform(get("/api/v1/invoices/spend/monthly"))
                .andExpect(jsonPath("$[0].key").value("2026-11"));
        mvc.perform(get("/api/v1/invoices/spend/suppliers")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/invoices/vat-check/01234567897"))
                .andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void unknownInvoiceIs404AndBadLimitIs400() throws Exception {
        when(invoices.findings("t-default", "x")).thenThrow(new InvoiceNotFoundException("x"));

        mvc.perform(get("/api/v1/invoices/x/findings")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/invoices").param("limit", "0")).andExpect(status().isBadRequest());
    }
}
