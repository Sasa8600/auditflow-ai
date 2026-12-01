package com.auditflow.api.adapter.out.vector.cache;

import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.Optional;

/** Cache turned off ({@code auditflow.cache.enabled=false}): always a miss. */
class NoopAnswerCache implements AnswerCache {

    @Override
    public Optional<GroundedAnswer> lookup(String tenantId, String question) {
        return Optional.empty();
    }

    @Override
    public void store(String tenantId, String question, GroundedAnswer answer) {
        // nothing to do
    }

    @Override
    public void invalidate(String tenantId) {
        // nothing to do
    }
}
