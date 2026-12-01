package com.auditflow.api.adapter.out.llm.tools;

import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.invoice.VatCheck;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** VAT number check and document search for the validator and compliance agents. */
@Component
public class ComplianceTools {

    static final int SEARCH_RESULTS = 4;

    private final QueryInvoicesUseCase invoices;
    private final SearchDocumentsUseCase search;

    public ComplianceTools(QueryInvoicesUseCase invoices, SearchDocumentsUseCase search) {
        this.invoices = invoices;
        this.search = search;
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "check_vat",
            description = "Check an Italian VAT number (partita IVA, 11 digits, optional IT prefix): format and check"
                    + " digit. Offline, no VIES lookup.")
    public VatCheck checkVat(@ToolParam(description = "VAT number") String vatNumber, ToolContext context) {
        ToolSupport.called(context, "check_vat", Map.of("vatNumber", String.valueOf(vatNumber)));
        ToolSupport.tenant(context); // tools only run inside a tenant's request
        return invoices.checkVatNumber(vatNumber);
    }

    @Tool(
            resultConverter = ToonResultConverter.class,
            name = "search_documents",
            description = "Hybrid search (meaning + exact words) over the user's indexed documents. Returns text"
                    + " passages with document id and chunk number to cite.")
    public List<Passage> searchDocuments(
            @ToolParam(description = "What to look for, in English or Italian") String query, ToolContext context) {
        ToolSupport.called(context, "search_documents", Map.of("query", String.valueOf(query)));
        return search.search(ToolSupport.tenant(context), query, SEARCH_RESULTS).stream()
                .map(Passage::from)
                .toList();
    }

    /** A search hit trimmed for the model: no scores or ranks, just what it needs to cite. */
    public record Passage(String documentId, int chunk, String fileName, String text) {

        static Passage from(SearchHit hit) {
            return new Passage(hit.documentId(), hit.chunkIndex(), hit.fileName(), hit.content());
        }
    }
}
