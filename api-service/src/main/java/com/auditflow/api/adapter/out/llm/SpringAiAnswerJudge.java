package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.application.port.out.AnswerJudge;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.Evaluator;
import org.springframework.stereotype.Component;

/**
 * LLM-as-judge with Spring AI's evaluators: {@link RelevancyEvaluator} (does the answer address the
 * question, given the context?) and {@link FactCheckingEvaluator} (is the answer supported by the
 * context?). The context is the same hybrid search the RAG pipeline uses. Temperature 0; both
 * evaluators expect a bare "yes"/"no" from the judge model.
 */
@Component
class SpringAiAnswerJudge implements AnswerJudge {

    private static final Logger log = LoggerFactory.getLogger(SpringAiAnswerJudge.class);
    private static final int CONTEXT_CHUNKS = 5;

    private final SearchDocumentsUseCase search;
    private final Evaluator relevancy;
    private final Evaluator factChecking;

    SpringAiAnswerJudge(ChatClient.Builder builder, SearchDocumentsUseCase search) {
        this.search = search;
        ChatClient.Builder judge =
                builder.clone().defaultOptions(ChatOptions.builder().temperature(0.0));
        this.relevancy = RelevancyEvaluator.builder().chatClientBuilder(judge).build();
        this.factChecking = FactCheckingEvaluator.builder(judge.clone()).build();
    }

    @Override
    public Judgement judge(String tenantId, String question, String answer) {
        List<Document> context = search.search(tenantId, question, CONTEXT_CHUNKS).stream()
                .map(hit -> new Document(hit.chunkId(), hit.content(), hit.metadata()))
                .toList();
        var request = new EvaluationRequest(question, context, answer);
        return new Judgement(pass(relevancy, request), pass(factChecking, request));
    }

    private static Boolean pass(Evaluator evaluator, EvaluationRequest request) {
        try {
            return evaluator.evaluate(request).isPass();
        } catch (RuntimeException e) {
            log.warn("{} failed: {}", evaluator.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }
}
