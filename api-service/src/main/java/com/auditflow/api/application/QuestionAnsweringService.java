package com.auditflow.api.application;

import com.auditflow.api.application.port.in.AskQuestionUseCase;
import com.auditflow.api.application.port.in.InvalidateAnswersUseCase;
import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Validates the question, serves it from the semantic cache when possible, otherwise asks {@link
 * GroundedAnswerPort} (retrieval + generation) and caches the result. Cache hits are audited here,
 * because no model call (and so no audit advisor) is involved.
 */
public class QuestionAnsweringService implements AskQuestionUseCase, InvalidateAnswersUseCase {

    public static final int MAX_QUESTION_CHARS = 2000;

    private static final Logger log = LoggerFactory.getLogger(QuestionAnsweringService.class);

    private final GroundedAnswerPort rag;
    private final AnswerCache cache;
    private final AuditTrail audit;
    private final Clock clock;

    public QuestionAnsweringService(GroundedAnswerPort rag, AnswerCache cache, AuditTrail audit, Clock clock) {
        this.rag = rag;
        this.cache = cache;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public GroundedAnswer ask(String tenantId, String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question must not be blank");
        }
        if (question.length() > MAX_QUESTION_CHARS) {
            throw new IllegalArgumentException("question must be at most " + MAX_QUESTION_CHARS + " characters");
        }
        String q = question.strip();
        long start = System.nanoTime();
        Optional<GroundedAnswer> cached = cache.lookup(tenantId, q);
        if (cached.isPresent()) {
            GroundedAnswer hit = cached.get().fromCache((System.nanoTime() - start) / 1_000_000);
            auditHit(tenantId, q, hit);
            return hit;
        }
        GroundedAnswer answer = rag.answer(tenantId, q);
        if (!answer.citations().isEmpty()) {
            // Only grounded answers are cached; a refusal may become answerable after the next upload.
            cache.store(tenantId, q, answer);
        }
        return answer;
    }

    @Override
    public void documentsChanged(String tenantId) {
        cache.invalidate(tenantId);
    }

    private void auditHit(String tenantId, String question, GroundedAnswer hit) {
        try {
            audit.record(new AuditRecord(
                    UUID.randomUUID().toString(),
                    clock.instant(),
                    tenantId,
                    null,
                    "ask",
                    null,
                    null,
                    hit.provider(),
                    hit.model(),
                    Checksums.sha256(question.getBytes(StandardCharsets.UTF_8)),
                    null,
                    null,
                    hit.latencyMs(),
                    AuditRecord.Outcome.OK,
                    0,
                    true,
                    hit.citations().stream()
                            .map(c -> c.documentId() + "#" + c.chunkIndex())
                            .toList()));
        } catch (RuntimeException e) {
            // Auditing must never fail the answer.
            log.warn("Could not audit cache hit: {}", e.getMessage());
        }
    }
}
