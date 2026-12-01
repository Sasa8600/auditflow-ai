package com.auditflow.api.adapter.in.mcp;

import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

/**
 * MCP prompts: reusable, parameterised instructions an MCP client can offer its user (e.g. as a
 * slash command), wired to this server's tools.
 */
@Component
class AuditPrompts {

    @McpPrompt(
            name = "supplier_review",
            description = "Review one supplier: spend trend, invoices and compliance findings.")
    public String supplierReview(
            @McpArg(name = "supplier", description = "Supplier name", required = true) String supplier) {
        return """
                Review the supplier "%s" for an audit.
                1. Use find_invoices with supplier="%s" to list their invoices.
                2. Use invoice_findings on each invoice that looks unusual and summarise HIGH findings first.
                3. Use top_suppliers to say where they rank by gross spend.
                Answer in the user's language, cite invoice numbers, and say plainly when data is missing.
                """.formatted(supplier, supplier);
    }

    @McpPrompt(name = "month_close_check", description = "Checklist for closing a month: spend and VAT anomalies.")
    public String monthCloseCheck(
            @McpArg(name = "month", description = "Month as YYYY-MM", required = true) String month) {
        return """
                Prepare the month-close check for %s.
                1. Use monthly_spend_summary for that month and the two before it; flag changes above 20%%.
                2. Use find_invoices for that month and invoice_findings on each; list every HIGH finding.
                3. Verify any partita IVA that a finding mentions with check_vat_number.
                Finish with a short list of actions for the accountant.
                """.formatted(month);
    }
}
