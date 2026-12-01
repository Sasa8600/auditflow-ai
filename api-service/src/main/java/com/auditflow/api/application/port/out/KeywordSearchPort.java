package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.search.RankedChunk;
import java.util.List;

/** Lexical search: chunks that contain the query terms (exact invoice numbers, VAT ids, names). */
public interface KeywordSearchPort {

    List<RankedChunk> matching(String tenantId, String query, int limit);
}
