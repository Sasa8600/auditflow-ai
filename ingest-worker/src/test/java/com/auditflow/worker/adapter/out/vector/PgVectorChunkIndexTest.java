package com.auditflow.worker.adapter.out.vector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.auditflow.worker.domain.index.IndexableDocument;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

class PgVectorChunkIndexTest {

    private final VectorStore store = mock(VectorStore.class);
    private final PgVectorChunkIndex index =
            new PgVectorChunkIndex(store, new IndexingProperties("nomic-embed-text", 768, 60, 20, 1000));

    @Test
    void splitsWithDeterministicIdsAndTenantMetadata() {
        var doc = new IndexableDocument("doc-1", "t-1", longText(), Map.of("fileName", "f.xml"));

        List<Document> first = index.chunk(doc);
        List<Document> second = index.chunk(doc);

        assertThat(first).hasSizeGreaterThan(1);
        assertThat(first)
                .extracting(Document::getId)
                .isEqualTo(second.stream().map(Document::getId).toList());
        assertThat(first.get(0).getId()).isEqualTo(PgVectorChunkIndex.chunkId("doc-1", 0));
        assertThat(first.get(1).getMetadata())
                .containsEntry("tenantId", "t-1")
                .containsEntry("documentId", "doc-1")
                .containsEntry("chunkIndex", 1)
                .containsEntry("fileName", "f.xml");
    }

    @Test
    @SuppressWarnings("unchecked")
    void replaceDeletesOldChunksThenAdds() {
        var result = index.replace(new IndexableDocument("doc-1", "t-1", longText(), Map.of()));

        var order = inOrder(store);
        var filter = ArgumentCaptor.forClass(Filter.Expression.class);
        order.verify(store).delete(filter.capture());
        var added = ArgumentCaptor.forClass(List.class);
        order.verify(store).add(added.capture());
        assertThat(filter.getValue().toString()).contains("documentId").contains("doc-1");
        assertThat(result.chunks()).isEqualTo(added.getValue().size());
        assertThat(result.embeddingModel()).isEqualTo("nomic-embed-text");
        assertThat(result.dimensions()).isEqualTo(768);
    }

    @Test
    void emptyTextOnlyDeletes() {
        var result = index.replace(new IndexableDocument("doc-1", "t-1", "", Map.of()));

        verify(store).delete(any(Filter.Expression.class));
        verify(store, never()).add(any());
        assertThat(result.chunks()).isZero();
    }

    private static String longText() {
        var text = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            text.append("Line ").append(i).append(": consulting services for the audit of invoices. ");
        }
        return text.toString();
    }
}
