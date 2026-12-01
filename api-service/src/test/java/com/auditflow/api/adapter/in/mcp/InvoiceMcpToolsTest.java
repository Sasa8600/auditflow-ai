package com.auditflow.api.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.VatCheck;
import com.auditflow.api.domain.search.SearchHit;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InvoiceMcpToolsTest {

    private final QueryInvoicesUseCase invoices = mock(QueryInvoicesUseCase.class);
    private final SearchDocumentsUseCase search = mock(SearchDocumentsUseCase.class);
    private final InvoiceMcpTools tools = new InvoiceMcpTools(invoices, search, new McpProperties("t-mcp"));

    @Test
    void findInvoicesUsesConfiguredTenantAndDefaults() {
        tools.findInvoices("2026-01-01", " ", "rossi", null, null);

        verify(invoices).find("t-mcp", new InvoiceFilter(LocalDate.of(2026, 1, 1), null, "rossi", null, 20));
    }

    @Test
    void spendFindingsAndVatDelegate() {
        tools.monthlySpend(null, "2026-11-30");
        tools.topSuppliers(null, null, null);
        tools.invoiceFindings("2026/0042");
        when(invoices.checkVatNumber("01234567897")).thenReturn(new VatCheck("01234567897", "IT", true, "ok"));

        assertThat(tools.checkVat("01234567897").valid()).isTrue();
        verify(invoices).spendByMonth("t-mcp", null, LocalDate.of(2026, 11, 30));
        verify(invoices).topSuppliers("t-mcp", null, null, 5);
        verify(invoices).findings("t-mcp", "2026/0042");
    }

    @Test
    void searchReturnsPassagesWithoutInternals() {
        when(search.search("t-mcp", "VAT", 5))
                .thenReturn(List.of(new SearchHit("c-1", "doc-a", 2, "VAT 22%", Map.of("k", "v"), 0.03, 1, 2)));

        assertThat(tools.searchDocuments("VAT", null))
                .containsExactly(new InvoiceMcpTools.Passage("doc-a", 2, "VAT 22%", 0.03));
    }

    @Test
    void badDateIsAClearError() {
        assertThatThrownBy(() -> tools.monthlySpend("01/11/2026", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("YYYY-MM-DD");
    }

    @Test
    void promptsMentionTheirArguments() {
        var prompts = new AuditPrompts();

        assertThat(prompts.supplierReview("Rossi Forniture"))
                .contains("\"Rossi Forniture\"")
                .contains("find_invoices");
        assertThat(prompts.monthCloseCheck("2026-11")).contains("2026-11").contains("20%");
    }
}
