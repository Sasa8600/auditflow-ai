package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.Optional;

/**
 * Semantic cache of grounded answers: a question that means the same as an earlier one (embedding
 * similarity above a threshold) gets the earlier answer, for the same tenant and the same version
 * of that tenant's documents. Implementations must never throw: a cache outage is a cache miss.
 */
public interface AnswerCache {

    Optional<GroundedAnswer> lookup(String tenantId, String question);

    void store(String tenantId, String question, GroundedAnswer answer);

    /** The tenant's documents changed: answers cached so far must not be served any more. */
    void invalidate(String tenantId);
}
