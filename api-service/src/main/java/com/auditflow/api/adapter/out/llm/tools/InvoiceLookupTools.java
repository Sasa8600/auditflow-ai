package com.auditflow.api.adapter.out.llm.tools;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** Read-only invoice lookups for the agents (Spring AI {@code @Tool} methods). */
@Component
public class InvoiceLookupTools {

    static final int MAX_RESULTS = 20;

    private final QueryInvoicesUseCase invoices;

    public InvoiceLookupTools(QueryInvoicesUseCase invoices) {
        this.invoices = invoices;
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "find_invoices",
            description = "Find extracted invoices, newest first. All filters are optional. Use it to look up an"
                    + " invoice by number, by supplier, or in a date range before answering about it.")
    public List<InvoiceSummary> findInvoices(
            @ToolParam(required = false, description = "Issue date from, YYYY-MM-DD") String from,
            @ToolParam(required = false, description = "Issue date to, YYYY-MM-DD") String to,
            @ToolParam(required = false, description = "Supplier name (partial) or exact VAT number") String supplier,
            @ToolParam(required = false, description = "Exact invoice number, e.g. 2026/0042") String invoiceNumber,
            @ToolParam(required = false, description = "Maximum results, 1-20, default 10") Integer limit,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("from", from);
        args.put("to", to);
        args.put("supplier", supplier);
        args.put("invoiceNumber", invoiceNumber);
        ToolSupport.called(context, "find_invoices", args);
        int max = limit == null ? 10 : Math.clamp(limit, 1, MAX_RESULTS);
        return invoices.find(
                ToolSupport.tenant(context),
                new InvoiceFilter(
                        ToolSupport.date(from),
                        ToolSupport.date(to),
                        ToolSupport.blankToNull(supplier),
                        ToolSupport.blankToNull(invoiceNumber),
                        max));
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "invoice_findings",
            description = "Compliance findings of one invoice (rule, severity INFO/WARN/HIGH, field, explanation)."
                    + " Accepts the document id or the invoice number.")
    public List<Finding> invoiceFindings(
            @ToolParam(description = "Document id or invoice number") String invoice, ToolContext context) {
        ToolSupport.called(context, "invoice_findings", Map.of("invoice", String.valueOf(invoice)));
        return invoices.findings(ToolSupport.tenant(context), invoice);
    }
}
