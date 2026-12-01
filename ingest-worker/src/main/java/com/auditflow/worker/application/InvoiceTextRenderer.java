package com.auditflow.worker.application;

import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns an extracted invoice into the text that gets embedded. Labelled, one fact per line: short
 * self-describing lines embed better than raw XML and keep each chunk understandable on its own.
 * The PDF text layer (if any) is appended, so wording that is not in the structured fields (payment
 * terms, notes) is searchable too.
 */
public final class InvoiceTextRenderer {

    private final int maxRawTextChars;

    public InvoiceTextRenderer(int maxRawTextChars) {
        this.maxRawTextChars = maxRawTextChars;
    }

    public String render(String fileName, StoredInvoice stored, String rawText) {
        Invoice invoice = stored.invoice();
        var text = new StringBuilder(1024);
        text.append("Invoice ")
                .append(invoice.invoiceNumber())
                .append(" (file ")
                .append(fileName == null ? "unknown" : fileName)
                .append(")\n");
        line(text, "Document type", invoice.documentType());
        line(text, "Issue date", invoice.issueDate());
        line(text, "Supplier", party(invoice.supplier()));
        line(text, "Customer", party(invoice.customer()));
        line(text, "Currency", invoice.currency());
        line(text, "Total net", amount(invoice.totalNet()));
        line(text, "Total VAT", amount(invoice.totalVat()));
        line(text, "Total gross", amount(invoice.totalGross()));
        line(text, "Extracted by", invoice.source());

        text.append("\nLines:\n");
        for (InvoiceLine l : invoice.lines()) {
            text.append("- Line ")
                    .append(l.lineNumber())
                    .append(": ")
                    .append(l.description())
                    .append(", quantity ")
                    .append(amount(l.quantity()))
                    .append(", unit price ")
                    .append(amount(l.unitPrice()))
                    .append(", net ")
                    .append(amount(l.netAmount()))
                    .append(", VAT ")
                    .append(amount(l.vatRate()))
                    .append("%\n");
        }

        if (!stored.findings().isEmpty()) {
            text.append("\nCompliance findings:\n");
            for (ComplianceFinding f : stored.findings()) {
                text.append("- [")
                        .append(f.severity())
                        .append("] ")
                        .append(f.ruleId())
                        .append(f.field() == null ? "" : " on " + f.field())
                        .append(": ")
                        .append(f.explanation())
                        .append('\n');
            }
        }

        if (rawText != null && !rawText.isBlank()) {
            String raw = rawText.strip();
            text.append("\nDocument text:\n")
                    .append(raw.length() > maxRawTextChars ? raw.substring(0, maxRawTextChars) : raw)
                    .append('\n');
        }
        return text.toString();
    }

    /** Metadata copied onto every chunk: shown in citations and usable as search filters. */
    public static Map<String, Object> metadata(String fileName, String contentType, Invoice invoice) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        putIfPresent(metadata, "fileName", fileName);
        putIfPresent(metadata, "contentType", contentType);
        metadata.put("docType", "INVOICE");
        putIfPresent(metadata, "invoiceNumber", invoice.invoiceNumber());
        putIfPresent(
                metadata,
                "issueDate",
                invoice.issueDate() == null ? null : invoice.issueDate().toString());
        if (invoice.supplier() != null) {
            putIfPresent(metadata, "supplierName", invoice.supplier().name());
            putIfPresent(metadata, "supplierVat", invoice.supplier().vatNumber());
        }
        return metadata;
    }

    private static void putIfPresent(Map<String, Object> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    private static void line(StringBuilder text, String label, Object value) {
        if (value != null && !value.toString().isBlank()) {
            text.append(label).append(": ").append(value).append('\n');
        }
    }

    private static String party(Party party) {
        if (party == null) {
            return null;
        }
        var s = new StringBuilder(party.name());
        if (party.vatNumber() != null) {
            s.append(", VAT number (P.IVA) ").append(party.vatNumber());
        }
        if (party.taxCode() != null) {
            s.append(", tax code (CF) ").append(party.taxCode());
        }
        if (party.country() != null) {
            s.append(", ").append(party.country());
        }
        return s.toString();
    }

    private static String amount(BigDecimal value) {
        return value == null ? "n/a" : value.toPlainString();
    }
}
