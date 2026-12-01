package com.auditflow.api.adapter.out.llm.tools;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

class AgentToolsTest {

    private final QueryInvoicesUseCase invoices = mock(QueryInvoicesUseCase.class);
    private final SearchDocumentsUseCase search = mock(SearchDocumentsUseCase.class);
    private final List<String> calls = new ArrayList<>();
    private final ToolContext context = new ToolContext(Map.of(
            ToolSupport.TENANT_ID, "t-1", ToolSupport.LISTENER, (ToolSupport.ToolListener) (n, a) -> calls.add(n)));

    @Test
    void findInvoicesUsesTenantFromContextAndClampsLimit() {
        new InvoiceLookupTools(invoices).findInvoices("2026-01-01", "null", " rossi ", "", 500, context);

        verify(invoices).find("t-1", new InvoiceFilter(LocalDate.of(2026, 1, 1), null, "rossi", null, 20));
        assertThat(calls).containsExactly("find_invoices");
    }

    @Test
    void findingsSpendAndVat() {
        when(invoices.checkVatNumber("01234567897")).thenReturn(new VatCheck("01234567897", "IT", true, "ok"));

        new InvoiceLookupTools(invoices).invoiceFindings("2026/0042", context);
        new SpendTools(invoices).monthlySpend(null, "2026-11-30", context);
        new SpendTools(invoices).topSuppliers(null, null, null, context);
        VatCheck check = new ComplianceTools(invoices, search).checkVat("01234567897", context);

        verify(invoices).findings("t-1", "2026/0042");
        verify(invoices).spendByMonth("t-1", null, LocalDate.of(2026, 11, 30));
        verify(invoices).topSuppliers("t-1", null, null, 5);
        assertThat(check.valid()).isTrue();
        assertThat(calls).containsExactly("invoice_findings", "monthly_spend_summary", "top_suppliers", "check_vat");
    }

    @Test
    void searchDocumentsReturnsCitablePassages() {
        when(search.search("t-1", "payment terms", 4))
                .thenReturn(List.of(new SearchHit("c", "doc-1", 2, "30 days", Map.of("fileName", "f.pdf"), 0.1, 1, 1)));

        var passages = new ComplianceTools(invoices, search).searchDocuments("payment terms", context);

        assertThat(passages).containsExactly(new ComplianceTools.Passage("doc-1", 2, "f.pdf", "30 days"));
    }

    @Test
    void toolsRefuseToRunWithoutTenantAndRejectBadDates() {
        var noTenant = new ToolContext(Map.of());
        assertThatThrownBy(() -> new SpendTools(invoices).monthlySpend(null, null, noTenant))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SpendTools(invoices).monthlySpend("01/10/2026", null, context))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("YYYY-MM-DD");
    }

    @Test
    void toolDefinitionsHaveSnakeCaseNamesAndHideToolContext() {
        ToolCallback[] callbacks = ToolCallbacks.from(
                new InvoiceLookupTools(invoices), new SpendTools(invoices), new ComplianceTools(invoices, search));

        assertThat(callbacks)
                .extracting(c -> c.getToolDefinition().name())
                .containsExactlyInAnyOrder(
                        "find_invoices",
                        "invoice_findings",
                        "monthly_spend_summary",
                        "top_suppliers",
                        "check_vat",
                        "search_documents");
        assertThat(callbacks)
                .allSatisfy(c -> assertThat(c.getToolDefinition().inputSchema()).doesNotContain("ToolContext"));
    }
}
