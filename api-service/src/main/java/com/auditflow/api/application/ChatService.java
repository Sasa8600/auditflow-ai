package com.auditflow.api.application;

import com.auditflow.api.application.port.in.ChatUseCase;
import com.auditflow.api.application.port.out.AgentRuntime;
import com.auditflow.api.application.port.out.ChatHistory;
import com.auditflow.api.application.port.out.ConversationStore;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;

/**
 * Chat orchestration (routing pattern): check the conversation belongs to the tenant (or create
 * it), pick an agent with the classifier (keyword fallback), then stream that agent's turn.
 */
public class ChatService implements ChatUseCase {

    public static final int MAX_MESSAGE_CHARS = 4000;

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ConversationStore conversations;
    private final ChatHistory history;
    private final IntentClassifier classifier;
    private final AgentRuntime runtime;

    public ChatService(
            ConversationStore conversations, ChatHistory history, IntentClassifier classifier, AgentRuntime runtime) {
        this.conversations = conversations;
        this.history = history;
        this.classifier = classifier;
        this.runtime = runtime;
    }

    @Override
    public Flux<ChatEvent> chat(String tenantId, String conversationId, String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
        if (message.length() > MAX_MESSAGE_CHARS) {
            throw new IllegalArgumentException("message must be at most " + MAX_MESSAGE_CHARS + " characters");
        }
        String text = message.strip();
        String id;
        if (conversationId == null || conversationId.isBlank()) {
            id = conversations.create(tenantId, title(text));
        } else {
            requireOwned(tenantId, conversationId);
            id = conversationId;
            conversations.touch(id);
        }
        AgentType agent = route(text);
        log.info("Conversation {} routed to {}", id, agent);
        return Flux.concat(Flux.just(new ChatEvent.Started(id, agent)), runtime.run(agent, tenantId, id, text));
    }

    @Override
    public List<ChatMessage> history(String tenantId, String conversationId) {
        requireOwned(tenantId, conversationId);
        return history.messages(conversationId);
    }

    @Override
    public void delete(String tenantId, String conversationId) {
        requireOwned(tenantId, conversationId);
        history.delete(conversationId);
        conversations.delete(conversationId);
    }

    AgentType route(String message) {
        try {
            AgentType agent = classifier.classify(message);
            return agent == null ? KeywordRouter.route(message) : agent;
        } catch (RuntimeException e) {
            log.warn("Intent classifier failed ({}), using keyword routing", e.getMessage());
            return KeywordRouter.route(message);
        }
    }

    private void requireOwned(String tenantId, String conversationId) {
        if (!conversations.exists(tenantId, conversationId)) {
            throw new ConversationNotFoundException(conversationId);
        }
    }

    private static String title(String message) {
        return message.length() <= 80 ? message : message.substring(0, 80) + "…";
    }
}
