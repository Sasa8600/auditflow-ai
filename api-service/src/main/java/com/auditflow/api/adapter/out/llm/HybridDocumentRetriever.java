package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.search.SearchHit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;

/**
 * Plugs our hybrid search (pgvector + full-text + RRF) into Spring AI's modular RAG as a {@link
 * DocumentRetriever}. The tenant travels in the advisor context ({@link Query#context()}), so one
 * retriever instance serves every tenant safely.
 */
class HybridDocumentRetriever implements DocumentRetriever {

    static final String TENANT_ID = "auditflow.tenantId";
    static final String DOCUMENT_ID = "documentId";
    static final String CHUNK_INDEX = "chunkIndex";
    static final String FILE_NAME = "fileName";

    private final SearchDocumentsUseCase search;
    private final int topK;

    HybridDocumentRetriever(SearchDocumentsUseCase search, int topK) {
        this.search = search;
        this.topK = topK;
    }

    @Override
    public List<Document> retrieve(Query query) {
        Object tenant = query.context().get(TENANT_ID);
        if (tenant == null) {
            // Fail closed: without a tenant we must not search anyone's documents.
            throw new IllegalStateException("No tenant in the RAG context");
        }
        List<Document> documents = search.search(tenant.toString(), query.text(), topK).stream()
                .map(HybridDocumentRetriever::toDocument)
                .toList();
        if (query.context().get(ChatTrace.KEY) instanceof ChatTrace trace) {
            trace.retrieved(documents); // streaming chat reads the sources from the trace
        }
        return documents;
    }

    static Document toDocument(SearchHit hit) {
        Map<String, Object> metadata = new HashMap<>(hit.metadata());
        metadata.put(DOCUMENT_ID, hit.documentId());
        metadata.put(CHUNK_INDEX, hit.chunkIndex());
        return Document.builder()
                .id(hit.chunkId())
                .text(hit.content())
                .metadata(metadata)
                .score(hit.score())
                .build();
    }
}
