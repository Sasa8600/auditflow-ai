package com.auditflow.api.application;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.application.port.out.KeywordSearchPort;
import com.auditflow.api.application.port.out.VectorSearchPort;
import com.auditflow.api.domain.search.RankedChunk;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hybrid search: vector (meaning) and full-text (exact terms) in parallel, fused with Reciprocal
 * Rank Fusion. Each retriever returns {@code topK × candidateMultiplier} candidates so a chunk that
 * is only mid-ranked in both lists can still make the final top-k.
 */
public class HybridSearchService implements SearchDocumentsUseCase {

    public static final int MAX_TOP_K = 20;

    private final VectorSearchPort vector;
    private final KeywordSearchPort keyword;
    private final int candidateMultiplier;
    private final int rrfK;

    public HybridSearchService(VectorSearchPort vector, KeywordSearchPort keyword, int candidateMultiplier, int rrfK) {
        this.vector = vector;
        this.keyword = keyword;
        this.candidateMultiplier = candidateMultiplier;
        this.rrfK = rrfK;
    }

    @Override
    public List<SearchHit> search(String tenantId, String query, int topK) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        if (topK < 1 || topK > MAX_TOP_K) {
            throw new IllegalArgumentException("topK must be between 1 and " + MAX_TOP_K);
        }
        String q = query.strip();
        int candidates = topK * candidateMultiplier;
        List<RankedChunk> semantic;
        List<RankedChunk> lexical;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var semanticFuture = CompletableFuture.supplyAsync(() -> vector.similar(tenantId, q, candidates), pool);
            var lexicalFuture = CompletableFuture.supplyAsync(() -> keyword.matching(tenantId, q, candidates), pool);
            semantic = semanticFuture.join();
            lexical = lexicalFuture.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
        List<SearchHit> fused = ReciprocalRankFusion.fuse(semantic, lexical, rrfK);
        return fused.size() > topK ? List.copyOf(fused.subList(0, topK)) : fused;
    }
}
