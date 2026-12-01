package com.auditflow.api.adapter.out.llm.audit;

import com.auditflow.api.adapter.out.llm.guardrail.PiiRedactionAdvisor;
import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClientMessageAggregator;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.core.Ordered;
import reactor.core.publisher.Flux;

/**
 * Outermost advisor: times every model call and emits one {@link AuditRecord} (tokens, latency,
 * model, PII count, cited chunks, outcome) through {@link AuditTrail}. It runs before the guardrails,
 * so refused requests are audited as {@link Outcome#BLOCKED}. Audit problems never fail a request.
 */
public class AuditAdvisor implements CallAdvisor, StreamAdvisor {

    /** Advisor param: tenant (same key as the RAG retriever and tools). */
    public static final String TENANT_ID = "auditflow.tenantId";

    /** Advisor param: which feature made the call ({@code ask}, {@code chat}, ...). */
    public static final String OPERATION = "auditflow.operation";

    /** Advisor param: answering agent. */
    public static final String AGENT = "auditflow.agent";

    static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 50;

    private static final Logger log = LoggerFactory.getLogger(AuditAdvisor.class);

    private final AuditTrail trail;
    private final String provider;
    private final String blockedResponse;
    private final Clock clock;

    public AuditAdvisor(AuditTrail trail, String provider, String blockedResponse, Clock clock) {
        this.trail = trail;
        this.provider = provider;
        this.blockedResponse = blockedResponse;
        this.clock = clock;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        String correlationId = MDC.get("correlationId");
        long start = System.nanoTime();
        try {
            ChatClientResponse response = chain.nextCall(request);
            emit(request, response, start, correlationId, null);
            return response;
        } catch (RuntimeException e) {
            emit(request, null, start, correlationId, e);
            throw e;
        }
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        String correlationId = MDC.get("correlationId");
        long start = System.nanoTime();
        return new ChatClientMessageAggregator()
                .aggregateChatClientResponse(
                        chain.nextStream(request), aggregated -> emit(request, aggregated, start, correlationId, null))
                .doOnError(e -> emit(request, null, start, correlationId, e));
    }

    private void emit(
            ChatClientRequest request, ChatClientResponse response, long start, String correlationId, Throwable error) {
        try {
            trail.record(record(request, response, (System.nanoTime() - start) / 1_000_000, correlationId, error));
        } catch (RuntimeException e) {
            log.warn("Could not emit AI audit record: {}", e.getMessage());
        }
    }

    AuditRecord record(
            ChatClientRequest request,
            ChatClientResponse response,
            long latencyMs,
            String correlationId,
            Throwable error) {
        Map<String, Object> context = response == null ? request.context() : response.context();
        ChatResponse chat = response == null ? null : response.chatResponse();
        String answer = chat == null || chat.getResult() == null
                ? null
                : chat.getResult().getOutput().getText();
        Outcome outcome =
                error != null ? Outcome.ERROR : Objects.equals(answer, blockedResponse) ? Outcome.BLOCKED : Outcome.OK;
        Usage usage = chat == null ? null : chat.getMetadata().getUsage();
        String model = chat == null ? null : chat.getMetadata().getModel();
        return new AuditRecord(
                UUID.randomUUID().toString(),
                clock.instant(),
                text(request.context().get(TENANT_ID), "unknown"),
                correlationId,
                text(request.context().get(OPERATION), "chat-client"),
                text(request.context().get(ChatMemory.CONVERSATION_ID), null),
                text(request.context().get(AGENT), null),
                provider,
                model == null || model.isBlank() ? null : model,
                sha256(request.prompt().getUserMessage().getText()),
                usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCompletionTokens(),
                latencyMs,
                outcome,
                context.get(PiiRedactionAdvisor.REDACTIONS) instanceof Integer n ? n : 0,
                false,
                chunkIds(context.get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT)));
    }

    @Override
    public String getName() {
        return "AuditAdvisor";
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    private static List<String> chunkIds(Object documents) {
        if (!(documents instanceof List<?> list)) {
            return List.of();
        }
        return list.stream()
                .filter(Document.class::isInstance)
                .map(d -> ((Document) d).getId())
                .toList();
    }

    private static String text(Object value, String fallback) {
        return value == null ? fallback : value.toString();
    }

    static String sha256(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
