package com.auditflow.api.application.port.out;

/** LLM-as-judge: is the answer relevant, and is it supported by the tenant's documents? */
public interface AnswerJudge {

    Judgement judge(String tenantId, String question, String answer);

    /** {@code null} fields mean the judge could not decide. */
    record Judgement(Boolean relevant, Boolean grounded) {}
}
