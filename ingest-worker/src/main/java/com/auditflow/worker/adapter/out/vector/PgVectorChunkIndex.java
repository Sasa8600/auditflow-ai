package com.auditflow.worker.adapter.out.vector;

import com.auditflow.worker.application.port.out.ChunkIndex;
import com.auditflow.worker.domain.index.IndexResult;
import com.auditflow.worker.domain.index.IndexableDocument;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

/**
 * {@link ChunkIndex} on Spring AI: {@link TokenTextSplitter} for chunking, {@link VectorStore}
 * (PgVectorStore) for embedding + storing. Chunk ids are name-based UUIDs of {@code
 * documentId:chunkIndex}, and the document's old chunks are deleted first, so re-indexing the same
 * document never leaves stale or duplicate chunks.
 */
@Component
class PgVectorChunkIndex implements ChunkIndex {

    static final String TENANT_ID = "tenantId";
    static final String DOCUMENT_ID = "documentId";
    static final String CHUNK_INDEX = "chunkIndex";

    private final VectorStore vectorStore;
    private final TokenTextSplitter splitter;
    private final IndexingProperties properties;

    PgVectorChunkIndex(VectorStore vectorStore, IndexingProperties properties) {
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.splitter = TokenTextSplitter.builder()
                .withChunkSize(properties.chunkSize())
                .withMinChunkSizeChars(properties.minChunkSizeChars())
                .withKeepSeparator(true)
                .build();
    }

    @Override
    public IndexResult replace(IndexableDocument document) {
        List<Document> chunks = chunk(document);
        vectorStore.delete(new FilterExpressionBuilder()
                .eq(DOCUMENT_ID, document.documentId())
                .build());
        if (!chunks.isEmpty()) {
            vectorStore.add(chunks); // embeds in batches, then upserts
        }
        return new IndexResult(chunks.size(), properties.embeddingModel(), properties.dimensions());
    }

    List<Document> chunk(IndexableDocument document) {
        Map<String, Object> metadata = new HashMap<>(document.metadata());
        metadata.put(TENANT_ID, document.tenantId());
        metadata.put(DOCUMENT_ID, document.documentId());
        List<Document> pieces =
                splitter.apply(List.of(Document.builder().text(document.text()).build()));
        List<Document> chunks = new ArrayList<>(pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            Map<String, Object> chunkMetadata = new HashMap<>(metadata);
            chunkMetadata.put(CHUNK_INDEX, i);
            chunks.add(Document.builder()
                    .id(chunkId(document.documentId(), i))
                    .text(pieces.get(i).getText())
                    .metadata(chunkMetadata)
                    .build());
        }
        return chunks;
    }

    static String chunkId(String documentId, int index) {
        return UUID.nameUUIDFromBytes((documentId + ":" + index).getBytes(StandardCharsets.UTF_8))
                .toString();
    }
}
