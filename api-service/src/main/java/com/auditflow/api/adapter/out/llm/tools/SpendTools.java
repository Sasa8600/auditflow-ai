package com.auditflow.api.adapter.out.llm.tools;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.domain.invoice.SpendBucket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Spend aggregations for the spend analyst. Typed, pre-defined queries instead of model-written
 * database queries: the model picks parameters, never the query itself (ADR 0010).
 */
@Component
public class SpendTools {

    private final QueryInvoicesUseCase invoices;

    public SpendTools(QueryInvoicesUseCase invoices) {
        this.invoices = invoices;
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "monthly_spend_summary",
            description = "Total spend per month (net, VAT, gross, number of invoices), one row per month and"
                    + " currency. Defaults to the last 12 months.")
    public List<SpendBucket> monthlySpend(
            @ToolParam(required = false, description = "From date, YYYY-MM-DD") String from,
            @ToolParam(required = false, description = "To date, YYYY-MM-DD") String to,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("from", from);
        args.put("to", to);
        ToolSupport.called(context, "monthly_spend_summary", args);
        return invoices.spendByMonth(ToolSupport.tenant(context), ToolSupport.date(from), ToolSupport.date(to));
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "top_suppliers",
            description = "Suppliers ranked by gross spend in a period (default last 12 months).")
    public List<SpendBucket> topSuppliers(
            @ToolParam(required = false, description = "From date, YYYY-MM-DD") String from,
            @ToolParam(required = false, description = "To date, YYYY-MM-DD") String to,
            @ToolParam(required = false, description = "How many suppliers, 1-20, default 5") Integer limit,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("from", from);
        args.put("to", to);
        args.put("limit", limit);
        ToolSupport.called(context, "top_suppliers", args);
        return invoices.topSuppliers(
                ToolSupport.tenant(context), ToolSupport.date(from), ToolSupport.date(to), limit == null ? 5 : limit);
    }
}
