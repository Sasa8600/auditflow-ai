package com.auditflow.api.adapter.out.llm;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Clock;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.bson.Document;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link ChatMemoryRepository} that stores a conversation as one MongoDB document with an ordered
 * {@code messages} array ({@code chat_memory}). Spring AI's {@code MongoChatMemoryRepository}
 * writes one document per message stamped with {@code Instant.now()}; messages saved in the same
 * millisecond tie on the sort key and come back in random order. One document per conversation
 * keeps the order by construction and makes {@link #saveAll} a single atomic replace.
 *
 * <p>Tool-call messages are not persisted (same as Spring AI's implementation): the window only
 * needs the user and assistant turns.
 */
@Component
class OrderedMongoChatMemoryRepository implements ChatMemoryRepository {

    static final String COLLECTION = "chat_memory";

    private final MongoTemplate mongo;
    private final Clock clock;

    OrderedMongoChatMemoryRepository(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    @Override
    public List<String> findConversationIds() {
        return mongo.findDistinct(query(where("_id").exists(true)), "_id", COLLECTION, String.class);
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        Document conversation = mongo.findById(conversationId, Document.class, COLLECTION);
        if (conversation == null) {
            return List.of();
        }
        return conversation.getList("messages", Document.class, List.of()).stream()
                .map(OrderedMongoChatMemoryRepository::toMessage)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        List<Document> rows = messages.stream()
                .filter(m -> m instanceof UserMessage
                        || m instanceof SystemMessage
                        || (m instanceof AssistantMessage a && !a.hasToolCalls()))
                .map(m -> new Document("type", m.getMessageType().name())
                        .append("content", Objects.requireNonNullElse(m.getText(), "")))
                .toList();
        mongo.save(
                new Document("_id", conversationId)
                        .append("messages", rows)
                        .append("updatedAt", Date.from(clock.instant())),
                COLLECTION);
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        mongo.remove(query(where("_id").is(conversationId)), COLLECTION);
    }

    private static Message toMessage(Document row) {
        String content = Objects.requireNonNullElse(row.getString("content"), "");
        return switch (row.getString("type")) {
            case "USER" -> new UserMessage(content);
            case "ASSISTANT" -> new AssistantMessage(content);
            case "SYSTEM" -> new SystemMessage(content);
            case null, default -> null;
        };
    }
}
