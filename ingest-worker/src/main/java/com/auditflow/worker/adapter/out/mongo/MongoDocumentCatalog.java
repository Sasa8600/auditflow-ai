package com.auditflow.worker.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.worker.application.port.out.DocumentCatalog;
import com.auditflow.worker.domain.index.StoredDocument;
import java.util.Optional;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/** Reads {@code documents} (owned by api-service); only the fields the indexer needs. */
@Component
class MongoDocumentCatalog implements DocumentCatalog {

    private final MongoTemplate mongo;

    MongoDocumentCatalog(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Optional<StoredDocument> find(String documentId) {
        var query = query(where("_id").is(documentId));
        query.fields().include("tenantId", "fileName", "contentType", "storagePath");
        Document doc = mongo.findOne(query, Document.class, MongoDocumentStatusUpdater.COLLECTION);
        return Optional.ofNullable(doc)
                .map(d -> new StoredDocument(
                        documentId,
                        d.getString("tenantId"),
                        d.getString("fileName"),
                        d.getString("contentType"),
                        d.getString("storagePath")));
    }
}
