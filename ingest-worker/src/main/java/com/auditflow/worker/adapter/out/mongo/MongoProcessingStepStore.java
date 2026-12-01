package com.auditflow.worker.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import java.time.Clock;
import java.util.Optional;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Collection {@code processing_steps}; {@code _id = documentId:STEP} is the idempotency key. */
@Component
class MongoProcessingStepStore implements ProcessingStepStore {

    static final String COLLECTION = "processing_steps";

    private final MongoTemplate mongo;
    private final Clock clock;

    MongoProcessingStepStore(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    @Override
    public Optional<StepStatus> status(String documentId, ProcessingStep step) {
        return find(documentId, step).map(d -> StepStatus.valueOf(d.getString("status")));
    }

    @Override
    public int startAttempt(String documentId, ProcessingStep step) {
        Update update = new Update()
                .setOnInsert("documentId", documentId)
                .setOnInsert("step", step.name())
                .set("status", StepStatus.IN_PROGRESS.name())
                .set("updatedAt", clock.instant())
                .inc("attempts", 1);
        Document doc = mongo.findAndModify(
                byId(documentId, step),
                update,
                FindAndModifyOptions.options().upsert(true).returnNew(true),
                Document.class,
                COLLECTION);
        return doc == null ? 1 : doc.getInteger("attempts", 1);
    }

    @Override
    public int attempts(String documentId, ProcessingStep step) {
        return find(documentId, step).map(d -> d.getInteger("attempts", 0)).orElse(0);
    }

    @Override
    public void markDone(String documentId, ProcessingStep step) {
        setStatus(
                documentId,
                step,
                new Update().set("status", StepStatus.DONE.name()).unset("lastError"));
    }

    @Override
    public void markFailed(String documentId, ProcessingStep step, String error) {
        setStatus(
                documentId,
                step,
                new Update().set("status", StepStatus.FAILED.name()).set("lastError", error));
    }

    private void setStatus(String documentId, ProcessingStep step, Update update) {
        update.set("updatedAt", clock.instant())
                .setOnInsert("documentId", documentId)
                .setOnInsert("step", step.name());
        mongo.upsert(byId(documentId, step), update, COLLECTION);
    }

    private Optional<Document> find(String documentId, ProcessingStep step) {
        return Optional.ofNullable(mongo.findOne(byId(documentId, step), Document.class, COLLECTION));
    }

    private static Query byId(String documentId, ProcessingStep step) {
        return query(where("_id").is(documentId + ":" + step.name()));
    }
}
