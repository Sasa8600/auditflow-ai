package com.auditflow.worker.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Updates {@code documents.status}, the collection owned by api-service. */
@Component
class MongoDocumentStatusUpdater implements DocumentStatusUpdater {

    static final String COLLECTION = "documents";

    private static final Logger log = LoggerFactory.getLogger(MongoDocumentStatusUpdater.class);

    private final MongoTemplate mongo;
    private final Clock clock;

    MongoDocumentStatusUpdater(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    @Override
    public void markValidated(String documentId) {
        setStatus(documentId, "VALIDATED");
    }

    @Override
    public void markExtracted(String documentId) {
        setStatus(documentId, "EXTRACTED");
    }

    @Override
    public void markIndexed(String documentId) {
        setStatus(documentId, "INDEXED");
    }

    @Override
    public void markFailed(String documentId) {
        setStatus(documentId, "FAILED");
    }

    private void setStatus(String documentId, String status) {
        var result = mongo.updateFirst(
                query(where("_id").is(documentId)),
                new Update().set("status", status).set("updatedAt", clock.instant()),
                COLLECTION);
        if (result.getMatchedCount() == 0) {
            log.warn("Document {} not found while setting status {}", documentId, status);
        }
    }
}
