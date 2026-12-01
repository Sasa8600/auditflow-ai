package com.auditflow.api.adapter.in.mcp;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.auditflow.api.domain.invoice.VatCheck;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * MCP tools (Streamable HTTP, {@code /mcp}): the same read-only use cases the agents use, offered to
 * any MCP client (Claude Desktop, IDEs, other agents). An inbound adapter, like a REST controller:
 * it parses arguments and calls a use case; it never touches a database directly.
 */
@Component
class InvoiceMcpTools {

    private final QueryInvoicesUseCase invoices;
    private final SearchDocumentsUseCase search;
    private final McpProperties properties;

    InvoiceMcpTools(QueryInvoicesUseCase invoices, SearchDocumentsUseCase search, McpProperties properties) {
        this.invoices = invoices;
        this.search = search;
        this.properties = properties;
    }

    @McpTool(
            name = "find_invoices",
            description = "Find extracted invoices, newest first. All filters are optional.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public List<InvoiceSummary> findInvoices(
            @McpToolParam(required = false, description = "Issued on or after, YYYY-MM-DD") String from,
            @McpToolParam(required = false, description = "Issued on or before, YYYY-MM-DD") String to,
            @McpToolParam(required = false, description = "Part of the supplier name") String supplier,
            @McpToolParam(required = false, description = "Exact invoice number") String invoiceNumber,
            @McpToolParam(required = false, description = "Max results, 1-100, default 20") Integer limit) {
        return invoices.find(
                properties.tenant(),
                new InvoiceFilter(
                        date(from), date(to), blankToNull(supplier), blankToNull(invoiceNumber), limit(limit, 20)));
    }

    @McpTool(
            name = "invoice_findings",
            description = "Compliance findings (VAT, totals, tax ids) of one invoice.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public List<Finding> invoiceFindings(@McpToolParam(description = "Document id or invoice number") String invoice) {
        return invoices.findings(properties.tenant(), invoice);
    }

    @McpTool(
            name = "monthly_spend_summary",
            description = "Net, VAT and gross spend per month (default: last 12 months).",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public List<SpendBucket> monthlySpend(
            @McpToolParam(required = false, description = "From date, YYYY-MM-DD") String from,
            @McpToolParam(required = false, description = "To date, YYYY-MM-DD") String to) {
        return invoices.spendByMonth(properties.tenant(), date(from), date(to));
    }

    @McpTool(
            name = "top_suppliers",
            description = "Suppliers ranked by gross spend (default: last 12 months, top 5).",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public List<SpendBucket> topSuppliers(
            @McpToolParam(required = false, description = "From date, YYYY-MM-DD") String from,
            @McpToolParam(required = false, description = "To date, YYYY-MM-DD") String to,
            @McpToolParam(required = false, description = "How many suppliers, 1-20, default 5") Integer limit) {
        return invoices.topSuppliers(properties.tenant(), date(from), date(to), limit(limit, 5));
    }

    @McpTool(
            name = "check_vat_number",
            description = "Check an Italian partita IVA offline (format and check digit).",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public VatCheck checkVat(@McpToolParam(description = "11-digit partita IVA, IT prefix allowed") String vatNumber) {
        return invoices.checkVatNumber(vatNumber);
    }

    @McpTool(
            name = "search_documents",
            description = "Hybrid (vector + keyword) search over the uploaded documents.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public List<Passage> searchDocuments(
            @McpToolParam(description = "What to look for") String query,
            @McpToolParam(required = false, description = "How many passages, 1-20, default 5") Integer topK) {
        return search.search(properties.tenant(), query, limit(topK, 5)).stream()
                .map(hit -> new Passage(hit.documentId(), hit.chunkIndex(), hit.content(), hit.score()))
                .toList();
    }

    /** A search hit without internal ranks and metadata. */
    record Passage(String documentId, int chunkIndex, String text, double score) {}

    private static int limit(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static LocalDate date(String value) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Dates must be YYYY-MM-DD, got: " + value, e);
        }
    }
}
