package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.search.RankedChunk;
import java.util.List;

/** Semantic search: chunks whose embedding is closest to the query embedding. */
public interface VectorSearchPort {

    List<RankedChunk> similar(String tenantId, String query, int limit);
}
