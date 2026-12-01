package com.auditflow.api.domain.eval;

import com.auditflow.api.domain.chat.AgentType;

/**
 * Outcome of one golden-set case.
 *
 * @param caseId golden-set id
 * @param routedAgent agent the router picked ({@code null} if routing failed)
 * @param routedCorrectly routed to the expected agent
 * @param factRecall share of expected facts found in the answer (0..1), {@code null} if not answered
 * @param cited the answer cites at least one source, {@code null} if not answered
 * @param relevant LLM judge: answer is relevant to the question and context ({@code null} = not judged)
 * @param grounded LLM judge: answer is supported by the retrieved context ({@code null} = not judged)
 * @param latencyMs answer latency (0 if not answered)
 * @param answer the answer text, for review
 * @param error error message if the case failed
 */
public record EvalCaseResult(
        String caseId,
        AgentType routedAgent,
        boolean routedCorrectly,
        Double factRecall,
        Boolean cited,
        Boolean relevant,
        Boolean grounded,
        long latencyMs,
        String answer,
        String error) {}
