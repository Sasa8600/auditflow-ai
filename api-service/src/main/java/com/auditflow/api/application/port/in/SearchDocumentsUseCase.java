package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.search.SearchHit;
import java.util.List;

/** Hybrid search over indexed document chunks of one tenant. */
public interface SearchDocumentsUseCase {

    /**
     * @param tenantId only this tenant's chunks are searched
     * @param query free text (English or Italian)
     * @param topK maximum number of hits
     * @return hits ordered by fused score, best first
     */
    List<SearchHit> search(String tenantId, String query, int topK);
}
