package com.auditflow.api.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.api.application.port.out.ConversationStore;
import java.time.Clock;
import java.util.Date;
import java.util.UUID;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** {@code conversations}: id, tenant, title. Messages live in Spring AI's {@code ai_chat_memory}. */
@Component
class MongoConversationStore implements ConversationStore {

    static final String COLLECTION = "conversations";

    private final MongoTemplate mongo;
    private final Clock clock;

    MongoConversationStore(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    @Override
    public String create(String tenantId, String title) {
        String id = UUID.randomUUID().toString();
        Date now = Date.from(clock.instant());
        mongo.insert(
                new Document("_id", id)
                        .append("tenantId", tenantId)
                        .append("title", title)
                        .append("createdAt", now)
                        .append("updatedAt", now),
                COLLECTION);
        return id;
    }

    @Override
    public boolean exists(String tenantId, String conversationId) {
        return mongo.exists(
                query(where("_id").is(conversationId).and("tenantId").is(tenantId)), COLLECTION);
    }

    @Override
    public void touch(String conversationId) {
        mongo.updateFirst(
                query(where("_id").is(conversationId)),
                new Update().set("updatedAt", Date.from(clock.instant())),
                COLLECTION);
    }

    @Override
    public void delete(String conversationId) {
        mongo.remove(query(where("_id").is(conversationId)), COLLECTION);
    }
}
