package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.adapter.out.llm.audit.AuditAdvisor;
import com.auditflow.api.adapter.out.llm.tools.ComplianceTools;
import com.auditflow.api.adapter.out.llm.tools.InvoiceLookupTools;
import com.auditflow.api.adapter.out.llm.tools.SpendTools;
import com.auditflow.api.adapter.out.llm.tools.ToolSupport;
import com.auditflow.api.application.port.out.AgentRuntime;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * One {@link ChatClient} per agent, built once: its own system prompt, its own tool set, shared
 * chat memory ({@link MessageChatMemoryAdvisor} over MongoDB). The document Q&A agent has the RAG
 * advisor instead of tools. A turn streams tokens; tool calls are pushed into the same stream
 * through the per-request {@link ChatTrace}.
 */
@Component
class SpringAiAgentRuntime implements AgentRuntime {

    private static final Logger log = LoggerFactory.getLogger(SpringAiAgentRuntime.class);

    private final Map<AgentType, ChatClient> agents = new EnumMap<>(AgentType.class);
    private final int snippetChars;
    private final String provider;
    private final Clock clock;

    SpringAiAgentRuntime(
            ChatClient.Builder builder,
            ChatMemory chatMemory,
            RagAdvisorFactory rag,
            InvoiceLookupTools lookup,
            SpendTools spend,
            ComplianceTools compliance,
            ResourceLoader resources,
            Clock clock,
            @Value("${spring.ai.model.chat:ollama}") String provider) {
        this.snippetChars = rag.properties().snippetChars();
        this.provider = provider;
        this.clock = clock;
        var memory = MessageChatMemoryAdvisor.builder(chatMemory).build();
        agents.put(
                AgentType.DOCUMENT_QA,
                agent(builder, resources, AgentType.DOCUMENT_QA)
                        .defaultAdvisors(memory, rag.create())
                        .build());
        agents.put(
                AgentType.INVOICE_VALIDATOR,
                agent(builder, resources, AgentType.INVOICE_VALIDATOR)
                        .defaultAdvisors(memory)
                        .defaultTools(lookup, compliance)
                        .build());
        agents.put(
                AgentType.COMPLIANCE_CHECKER,
                agent(builder, resources, AgentType.COMPLIANCE_CHECKER)
                        .defaultAdvisors(memory)
                        .defaultTools(lookup, compliance)
                        .build());
        agents.put(
                AgentType.SPEND_ANALYST,
                agent(builder, resources, AgentType.SPEND_ANALYST)
                        .defaultAdvisors(memory)
                        .defaultTools(spend, lookup)
                        .build());
    }

    private static ChatClient.Builder agent(ChatClient.Builder builder, ResourceLoader resources, AgentType type) {
        String file = "classpath:prompts/agents/" + type.name().toLowerCase(Locale.ROOT) + ".st";
        return builder.clone().defaultSystem(resources.getResource(file));
    }

    @Override
    public Flux<ChatEvent> run(AgentType agent, String tenantId, String conversationId, String message) {
        ChatTrace trace = new ChatTrace();
        StringBuilder answer = new StringBuilder();
        Flux<ChatEvent> tokens = agents
                .get(agent)
                .prompt()
                .system(sp -> sp.param("today", LocalDate.now(clock).toString()))
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId)
                        .param(HybridDocumentRetriever.TENANT_ID, tenantId)
                        .param(ChatTrace.KEY, trace)
                        .param(AuditAdvisor.OPERATION, "chat")
                        .param(AuditAdvisor.AGENT, agent.name()))
                .toolContext(Map.of(ToolSupport.TENANT_ID, tenantId, ToolSupport.LISTENER, trace))
                .stream()
                .content()
                .doOnNext(answer::append)
                .<ChatEvent>map(ChatEvent.Token::new)
                .doFinally(signal -> trace.events().tryEmitComplete());
        Mono<ChatEvent> done = Mono.fromSupplier(() -> new ChatEvent.Completed(
                conversationId,
                agent,
                answer.toString(),
                Citations.of(answer.toString(), trace.sources(), snippetChars),
                trace.tools()));
        return Flux.merge(trace.events().asFlux(), tokens).concatWith(done).onErrorResume(e -> {
            log.error("Agent {} failed on conversation {} ({})", agent, conversationId, provider, e);
            return Flux.just(new ChatEvent.Failed("The " + provider + " chat model failed, please retry"));
        });
    }
}
