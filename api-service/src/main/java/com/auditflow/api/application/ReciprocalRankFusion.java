package com.auditflow.api.application;

import com.auditflow.api.domain.search.RankedChunk;
import com.auditflow.api.domain.search.SearchHit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reciprocal Rank Fusion (Cormack et al., 2009): {@code score(d) = Σ 1 / (k + rank_i(d))}.
 *
 * <p>Uses only ranks, never raw scores, so cosine similarity and {@code ts_rank_cd} (different
 * scales) can be combined without normalisation. A chunk found by both retrievers beats a chunk
 * ranked first by only one of them. {@code k = 60} is the value from the paper.
 */
public final class ReciprocalRankFusion {

    public static final int DEFAULT_K = 60;

    private ReciprocalRankFusion() {}

    public static List<SearchHit> fuse(List<RankedChunk> vector, List<RankedChunk> keyword, int k) {
        if (k < 1) {
            throw new IllegalArgumentException("k must be >= 1");
        }
        Map<String, Acc> byId = new LinkedHashMap<>();
        for (int i = 0; i < vector.size(); i++) {
            RankedChunk c = vector.get(i);
            Acc acc = byId.computeIfAbsent(c.chunkId(), id -> new Acc(c));
            acc.score += 1.0 / (k + i + 1);
            acc.vectorRank = i + 1;
        }
        for (int i = 0; i < keyword.size(); i++) {
            RankedChunk c = keyword.get(i);
            Acc acc = byId.computeIfAbsent(c.chunkId(), id -> new Acc(c));
            acc.score += 1.0 / (k + i + 1);
            acc.keywordRank = i + 1;
        }
        List<SearchHit> hits = new ArrayList<>(byId.size());
        for (Acc a : byId.values()) {
            hits.add(new SearchHit(
                    a.chunk.chunkId(),
                    a.chunk.documentId(),
                    a.chunk.chunkIndex(),
                    a.chunk.content(),
                    a.chunk.metadata(),
                    a.score,
                    a.vectorRank,
                    a.keywordRank));
        }
        // Stable sort: on equal scores the vector order wins (it was inserted first).
        hits.sort(Comparator.comparingDouble(SearchHit::score).reversed());
        return hits;
    }

    private static final class Acc {
        private final RankedChunk chunk;
        private double score;
        private Integer vectorRank;
        private Integer keywordRank;

        private Acc(RankedChunk chunk) {
            this.chunk = chunk;
        }
    }
}
