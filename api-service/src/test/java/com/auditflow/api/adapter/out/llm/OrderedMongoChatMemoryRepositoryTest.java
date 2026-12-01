package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

class OrderedMongoChatMemoryRepositoryTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final OrderedMongoChatMemoryRepository repository = new OrderedMongoChatMemoryRepository(
            mongo, Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void savesOneOrderedDocumentWithoutToolMessages() {
        List<Message> messages = List.of(
                new SystemMessage("sys"),
                new UserMessage("q1"),
                AssistantMessage.builder()
                        .content("")
                        .toolCalls(List.of(new AssistantMessage.ToolCall("1", "function", "find_invoices", "{}")))
                        .build(),
                ToolResponseMessage.builder()
                        .responses(List.of(new ToolResponseMessage.ToolResponse("1", "find_invoices", "[]")))
                        .build(),
                new AssistantMessage("a1"));

        repository.saveAll("c-1", messages);

        var saved = ArgumentCaptor.forClass(Document.class);
        verify(mongo).save(saved.capture(), eq(OrderedMongoChatMemoryRepository.COLLECTION));
        assertThat(saved.getValue().getString("_id")).isEqualTo("c-1");
        assertThat(saved.getValue().getList("messages", Document.class))
                .extracting(d -> d.getString("type") + ":" + d.getString("content"))
                .containsExactly("SYSTEM:sys", "USER:q1", "ASSISTANT:a1");
    }

    @Test
    void readsMessagesInStoredOrder() {
        when(mongo.findById("c-1", Document.class, OrderedMongoChatMemoryRepository.COLLECTION))
                .thenReturn(new Document("_id", "c-1")
                        .append(
                                "messages",
                                List.of(
                                        new Document(Map.of("type", "USER", "content", "q1")),
                                        new Document(Map.of("type", "ASSISTANT", "content", "a1")),
                                        new Document(Map.of("type", "SYSTEM", "content", "s")),
                                        new Document(Map.of("type", "TOOL", "content", "x")))));

        List<Message> messages = repository.findByConversationId("c-1");

        assertThat(messages)
                .extracting(Message::getMessageType)
                .containsExactly(MessageType.USER, MessageType.ASSISTANT, MessageType.SYSTEM);
        assertThat(messages.get(1).getText()).isEqualTo("a1");
    }

    @Test
    void unknownConversationIsEmptyAndDeleteRemoves() {
        assertThat(repository.findByConversationId("nope")).isEmpty();

        repository.deleteByConversationId("c-1");

        verify(mongo).remove(any(Query.class), eq(OrderedMongoChatMemoryRepository.COLLECTION));
    }

    @Test
    void listsConversationIds() {
        when(mongo.findDistinct(any(Query.class), eq("_id"), eq("chat_memory"), eq(String.class)))
                .thenReturn(List.of("c-1"));

        assertThat(repository.findConversationIds()).containsExactly("c-1");
    }
}
