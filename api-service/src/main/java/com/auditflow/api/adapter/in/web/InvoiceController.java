package com.auditflow.api.adapter.in.web;

import com.auditflow.api.adapter.in.web.tenant.CurrentTenant;
import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.auditflow.api.domain.invoice.VatCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read API over extracted invoices; the same use case backs the agents' tools. */
@RestController
@RequestMapping("/api/v1/invoices")
@Tag(name = "Invoices")
class InvoiceController {

    private final QueryInvoicesUseCase invoices;

    InvoiceController(QueryInvoicesUseCase invoices) {
        this.invoices = invoices;
    }

    @Operation(summary = "List invoices, newest first")
    @GetMapping
    List<InvoiceSummary> list(
            @CurrentTenant String tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String invoiceNumber,
            @RequestParam(defaultValue = "20") int limit) {
        return invoices.find(tenantId, new InvoiceFilter(from, to, supplier, invoiceNumber, limit));
    }

    @Operation(summary = "Compliance findings of an invoice (document id or invoice number)")
    @GetMapping("/{id}/findings")
    List<Finding> findings(@CurrentTenant String tenantId, @PathVariable String id) {
        return invoices.findings(tenantId, id);
    }

    @Operation(summary = "Spend per month (default: last 12 months)")
    @GetMapping("/spend/monthly")
    List<SpendBucket> monthly(
            @CurrentTenant String tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return invoices.spendByMonth(tenantId, from, to);
    }

    @Operation(summary = "Top suppliers by gross spend")
    @GetMapping("/spend/suppliers")
    List<SpendBucket> suppliers(
            @CurrentTenant String tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "5") int limit) {
        return invoices.topSuppliers(tenantId, from, to, limit);
    }

    @Operation(summary = "Check an Italian VAT number (partita IVA) offline")
    @GetMapping("/vat-check/{vatNumber}")
    VatCheck vatCheck(@PathVariable String vatNumber) {
        return invoices.checkVatNumber(vatNumber);
    }
}
