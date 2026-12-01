package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Flyway schema + PgVectorStore + full-text search + RRF against a real pgvector database. */
class HybridSearchIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private SearchDocumentsUseCase search;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void seed() {
        jdbc.sql("DELETE FROM document_chunk").update();
        vectorStore.add(List.of(
                chunk("t-1", "doc-a", 0, "Invoice 2026/0042 from Rossi Forniture. Total VAT 176.00 EUR."),
                chunk("t-1", "doc-b", 0, "Invoice 2026/0107 from Verdi Logistica. Transport services, VAT 22%."),
                chunk("t-1", "doc-c", 0, "Payment terms: bank transfer within 30 days end of month."),
                chunk("t-2", "doc-x", 0, "Invoice 2026/0042 of another tenant, must never be returned.")));
    }

    @Test
    void generatedColumnsAreFilledFromMetadata() {
        var row = jdbc.sql("SELECT tenant_id, document_id, chunk_index FROM document_chunk WHERE document_id = 'doc-b'")
                .query((rs, n) -> List.of(rs.getString(1), rs.getString(2), rs.getInt(3)))
                .single();
        assertThat(row).containsExactly("t-1", "doc-b", 0);
    }

    @Test
    void exactInvoiceNumberIsFoundByBothRetrieversAndRankedFirst() {
        List<SearchHit> hits = search.search("t-1", "invoice 2026/0042 VAT", 3);

        assertThat(hits).isNotEmpty();
        SearchHit best = hits.get(0);
        assertThat(best.documentId()).isEqualTo("doc-a");
        assertThat(best.keywordRank()).isEqualTo(1);
        assertThat(best.vectorRank()).isNotNull();
        assertThat(best.metadata()).containsEntry("fileName", "doc-a.xml").doesNotContainKey("tenantId");
    }

    @Test
    void neverReturnsAnotherTenantsChunks() {
        List<SearchHit> hits = search.search("t-1", "2026/0042 another tenant", 10);

        assertThat(hits).extracting(SearchHit::documentId).doesNotContain("doc-x");
        assertThat(search.search("t-2", "2026/0042", 10))
                .extracting(SearchHit::documentId)
                .containsOnly("doc-x");
    }

    private static Document chunk(String tenant, String documentId, int index, String text) {
        return Document.builder()
                .id(UUID.nameUUIDFromBytes((documentId + ":" + index).getBytes())
                        .toString())
                .text(text)
                .metadata(Map.of(
                        "tenantId", tenant,
                        "documentId", documentId,
                        "chunkIndex", index,
                        "fileName", documentId + ".xml"))
                .build();
    }
}
