package com.auditflow.api.application;

import com.auditflow.api.application.port.in.EvaluateUseCase;
import com.auditflow.api.application.port.out.AnswerJudge;
import com.auditflow.api.application.port.out.EvalRunStore;
import com.auditflow.api.application.port.out.GoldenSet;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.eval.EvalCase;
import com.auditflow.api.domain.eval.EvalCaseResult;
import com.auditflow.api.domain.eval.EvalRun;
import com.auditflow.api.domain.eval.EvalScores;
import com.auditflow.api.domain.eval.FactMatcher;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the golden set: routing accuracy (classifier), then for answered cases the RAG answer
 * straight from {@link GroundedAnswerPort} (never the cache), scored deterministically (fact
 * recall, citation present) and optionally by an LLM judge (relevancy, groundedness).
 * Cases run one after another: local models handle one request at a time anyway.
 */
public class EvaluationService implements EvaluateUseCase {

    private static final Logger log = LoggerFactory.getLogger(EvaluationService.class);

    private final GoldenSet goldenSet;
    private final IntentClassifier classifier;
    private final GroundedAnswerPort rag;
    private final AnswerJudge judge;
    private final EvalRunStore store;
    private final Clock clock;
    private final String provider;

    public EvaluationService(
            GoldenSet goldenSet,
            IntentClassifier classifier,
            GroundedAnswerPort rag,
            AnswerJudge judge,
            EvalRunStore store,
            Clock clock,
            String provider) {
        this.goldenSet = goldenSet;
        this.classifier = classifier;
        this.rag = rag;
        this.judge = judge;
        this.store = store;
        this.clock = clock;
        this.provider = provider;
    }

    @Override
    public EvalRun run(String tenantId, boolean withJudge) {
        Instant started = clock.instant();
        List<EvalCaseResult> results = new ArrayList<>();
        String model = null;
        for (EvalCase c : goldenSet.cases()) {
            AgentType routed = route(c.question());
            if (!c.answered()) {
                results.add(new EvalCaseResult(
                        c.id(), routed, routed == c.expectedAgent(), null, null, null, null, 0, null, null));
                continue;
            }
            try {
                long start = System.nanoTime();
                GroundedAnswer answer = rag.answer(tenantId, c.question());
                long latencyMs = (System.nanoTime() - start) / 1_000_000;
                model = model == null ? answer.model() : model;
                AnswerJudge.Judgement judgement = withJudge
                        ? judge.judge(tenantId, c.question(), answer.answer())
                        : new AnswerJudge.Judgement(null, null);
                results.add(new EvalCaseResult(
                        c.id(),
                        routed,
                        routed == c.expectedAgent(),
                        factRecall(c.expectedFacts(), answer.answer()),
                        answer.citations().stream().anyMatch(Citation::cited),
                        judgement.relevant(),
                        judgement.grounded(),
                        latencyMs,
                        answer.answer(),
                        null));
            } catch (RuntimeException e) {
                log.warn("Eval case {} failed: {}", c.id(), e.getMessage());
                results.add(new EvalCaseResult(
                        c.id(), routed, routed == c.expectedAgent(), 0.0, false, null, null, 0, null, e.getMessage()));
            }
        }
        EvalRun run = new EvalRun(
                UUID.randomUUID().toString(),
                tenantId,
                started,
                clock.instant(),
                provider,
                model,
                withJudge,
                EvalScores.of(results),
                results);
        store.save(run);
        return run;
    }

    @Override
    public Optional<EvalRun> latest(String tenantId) {
        return store.latest(tenantId);
    }

    private AgentType route(String question) {
        try {
            return classifier.classify(question);
        } catch (RuntimeException e) {
            log.warn("Router failed during eval: {}", e.getMessage());
            return null;
        }
    }

    static double factRecall(List<String> facts, String answer) {
        if (facts.isEmpty()) {
            return 1.0;
        }
        long found = facts.stream().filter(f -> FactMatcher.contains(answer, f)).count();
        return found / (double) facts.size();
    }
}
