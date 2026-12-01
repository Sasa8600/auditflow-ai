package com.auditflow.api.adapter.out.vector;

import com.auditflow.api.application.port.out.VectorSearchPort;
import com.auditflow.api.config.SearchProperties;
import com.auditflow.api.domain.search.RankedChunk;
import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

/**
 * Semantic search through Spring AI's {@link VectorStore} (PgVectorStore, cosine distance, HNSW).
 * The tenant filter is a portable filter expression, translated by Spring AI into a JSONPath
 * predicate on {@code metadata}.
 */
@Component
class PgVectorSearchAdapter implements VectorSearchPort {

    private final VectorStore vectorStore;
    private final double similarityThreshold;

    PgVectorSearchAdapter(VectorStore vectorStore, SearchProperties properties) {
        this.vectorStore = vectorStore;
        this.similarityThreshold = properties.similarityThreshold();
    }

    @Override
    public List<RankedChunk> similar(String tenantId, String query, int limit) {
        var request = SearchRequest.builder()
                .query(query)
                .topK(limit)
                .similarityThreshold(similarityThreshold)
                .filterExpression(
                        new FilterExpressionBuilder().eq("tenantId", tenantId).build())
                .build();
        return vectorStore.similaritySearch(request).stream()
                .map(PgVectorSearchAdapter::toChunk)
                .toList();
    }

    static RankedChunk toChunk(Document doc) {
        var metadata = doc.getMetadata();
        return new RankedChunk(
                doc.getId(),
                String.valueOf(metadata.get("documentId")),
                ChunkMetadata.chunkIndex(metadata),
                doc.getText(),
                ChunkMetadata.publicFields(metadata),
                doc.getScore() == null ? 0.0 : doc.getScore());
    }
}
