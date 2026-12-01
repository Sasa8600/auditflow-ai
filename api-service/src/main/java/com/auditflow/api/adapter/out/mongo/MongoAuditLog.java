package com.auditflow.api.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.api.application.port.out.AuditLog;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * {@code ai_audit_events}: one document per audited call, {@code _id} = event id (idempotent
 * upsert), TTL index on {@code occurredAt} (default 30 days, GDPR storage limitation).
 */
@Component
class MongoAuditLog implements AuditLog {

    static final String COLLECTION = "ai_audit_events";

    private final MongoTemplate mongo;
    private final Duration retention;
    private volatile boolean indexed;

    MongoAuditLog(MongoTemplate mongo, @Value("${auditflow.audit.retention:30d}") Duration retention) {
        this.mongo = mongo;
        this.retention = retention;
    }

    @Override
    public void save(AuditRecord r) {
        ensureIndexes();
        mongo.save(
                new Document("_id", r.id())
                        .append("occurredAt", Date.from(r.occurredAt()))
                        .append("tenantId", r.tenantId())
                        .append("correlationId", r.correlationId())
                        .append("operation", r.operation())
                        .append("conversationId", r.conversationId())
                        .append("agent", r.agent())
                        .append("provider", r.provider())
                        .append("model", r.model())
                        .append("promptSha256", r.promptSha256())
                        .append("promptTokens", r.promptTokens())
                        .append("completionTokens", r.completionTokens())
                        .append("latencyMs", r.latencyMs())
                        .append("outcome", r.outcome().name())
                        .append("piiRedactions", r.piiRedactions())
                        .append("cacheHit", r.cacheHit())
                        .append("citedChunkIds", r.citedChunkIds()),
                COLLECTION);
    }

    @Override
    public List<AuditRecord> recent(String tenantId, int limit) {
        return mongo
                .find(
                        query(where("tenantId").is(tenantId))
                                .with(Sort.by(Sort.Direction.DESC, "occurredAt"))
                                .limit(limit),
                        Document.class,
                        COLLECTION)
                .stream()
                .map(MongoAuditLog::fromDocument)
                .toList();
    }

    private void ensureIndexes() {
        if (!indexed) {
            var ops = mongo.indexOps(COLLECTION);
            ops.createIndex(new Index().on("occurredAt", Sort.Direction.ASC).expire(retention));
            ops.createIndex(new Index().on("tenantId", Sort.Direction.ASC).on("occurredAt", Sort.Direction.DESC));
            indexed = true;
        }
    }

    static AuditRecord fromDocument(Document d) {
        return new AuditRecord(
                d.getString("_id"),
                d.getDate("occurredAt").toInstant(),
                d.getString("tenantId"),
                d.getString("correlationId"),
                d.getString("operation"),
                d.getString("conversationId"),
                d.getString("agent"),
                d.getString("provider"),
                d.getString("model"),
                d.getString("promptSha256"),
                d.getInteger("promptTokens"),
                d.getInteger("completionTokens"),
                ((Number) d.get("latencyMs")).longValue(),
                Outcome.valueOf(d.getString("outcome")),
                d.getInteger("piiRedactions", 0),
                d.getBoolean("cacheHit", false),
                d.getList("citedChunkIds", String.class, List.of()));
    }
}
