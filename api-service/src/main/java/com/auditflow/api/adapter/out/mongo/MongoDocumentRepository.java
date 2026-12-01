package com.auditflow.api.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.api.application.port.out.DocumentRepository;
import com.auditflow.api.application.port.out.DuplicateDocumentException;
import com.auditflow.api.domain.Document;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.stereotype.Repository;

/** {@link DocumentRepository} on MongoDB. Unique indexes enforce dedupe under concurrency. */
@Repository
class MongoDocumentRepository implements DocumentRepository {

    private final MongoTemplate mongo;

    MongoDocumentRepository(MongoTemplate mongo) {
        this.mongo = mongo;
        createIndexes();
    }

    private void createIndexes() {
        IndexOperations ops = mongo.indexOps(DocumentEntity.class);
        ops.createIndex(new Index()
                .on("tenantId", Sort.Direction.ASC)
                .on("sha256", Sort.Direction.ASC)
                .unique()
                .named("ux_tenant_sha256"));
        ops.createIndex(new Index()
                .on("tenantId", Sort.Direction.ASC)
                .on("idempotencyKey", Sort.Direction.ASC)
                .unique()
                .partial(PartialIndexFilter.of(where("idempotencyKey").exists(true)))
                .named("ux_tenant_idempotency_key"));
    }

    @Override
    public Document insert(Document document) {
        try {
            return mongo.insert(DocumentEntity.from(document)).toDomain();
        } catch (DuplicateKeyException e) {
            throw new DuplicateDocumentException("Document already exists for tenant " + document.tenantId(), e);
        }
    }

    @Override
    public Optional<Document> findById(String id) {
        return Optional.ofNullable(mongo.findById(id, DocumentEntity.class)).map(DocumentEntity::toDomain);
    }

    @Override
    public Optional<Document> findByIdempotencyKey(String tenantId, String idempotencyKey) {
        return findOne("idempotencyKey", tenantId, idempotencyKey);
    }

    @Override
    public Optional<Document> findBySha256(String tenantId, String sha256) {
        return findOne("sha256", tenantId, sha256);
    }

    @Override
    public void deleteById(String id) {
        mongo.remove(query(where("_id").is(id)), DocumentEntity.class);
    }

    private Optional<Document> findOne(String field, String tenantId, String value) {
        return Optional.ofNullable(mongo.findOne(
                        query(where("tenantId").is(tenantId).and(field).is(value)), DocumentEntity.class))
                .map(DocumentEntity::toDomain);
    }
}
