package com.auditflow.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.common.event.DocFailedV1;
import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mongodb.MongoDBContainer;

/** doc.ingested → validate → Mongo, plus retry and DLQ paths, against real Kafka and MongoDB. */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class IngestPipelineIntegrationTest {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.1");

    @Container
    @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:8.0");

    @TempDir
    static Path storage;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private EventCodec codec;

    @Test
    void validDocumentBecomesValidatedAndDuplicateEventIsIgnored() throws Exception {
        String id = UUID.randomUUID().toString();
        byte[] content = "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8);
        String path = writeFile(id, content);
        insertDocument(id);

        send(id, sha256(content), path);
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(documentStatus(id)).isEqualTo("VALIDATED"));

        send(id, sha256(content), path); // redelivery / duplicate
        Thread.sleep(1500);
        Document step = step(id);
        assertThat(step.getString("status")).isEqualTo("DONE");
        assertThat(step.getInteger("attempts")).isEqualTo(1);
    }

    @Test
    void checksumMismatchGoesStraightToDlq() throws Exception {
        String id = UUID.randomUUID().toString();
        String path = writeFile(id, "tampered".getBytes(StandardCharsets.UTF_8));
        insertDocument(id);

        send(id, "0".repeat(64), path);

        EventEnvelope<DocFailedV1> failed = awaitDocFailed(id);
        assertThat(failed.tenantId()).isEqualTo("t-1");
        assertThat(failed.correlationId()).isEqualTo("corr-" + id);
        assertThat(failed.payload().errorType()).isEqualTo("ChecksumMismatchException");
        assertThat(failed.payload().attempts()).isEqualTo(1);
        assertThat(failed.payload().sourceTopic()).isEqualTo(Topics.DOC_INGESTED);
        assertThat(documentStatus(id)).isEqualTo("FAILED");
        assertThat(step(id).getString("status")).isEqualTo("FAILED");
    }

    @Test
    void missingFileIsRetriedThenDeadLettered() {
        String id = UUID.randomUUID().toString();
        insertDocument(id);

        send(id, "0".repeat(64), storage.resolve("does-not-exist").toString());

        EventEnvelope<DocFailedV1> failed = awaitDocFailed(id);
        assertThat(failed.payload().errorType()).isEqualTo("RawFileMissingException");
        assertThat(failed.payload().attempts()).isEqualTo(3); // 1 + 2 retries (test profile)
    }

    @Test
    void malformedEventIsDeadLettered() {
        String id = UUID.randomUUID().toString();

        kafka.send(Topics.DOC_INGESTED, id, "{not json");

        EventEnvelope<DocFailedV1> failed = awaitDocFailed(id);
        assertThat(failed.payload().errorType()).isEqualTo("InvalidEventException");
        assertThat(failed.tenantId()).isEqualTo("unknown");
    }

    private void send(String id, String sha256, String path) {
        var payload = new DocIngestedV1(id, "invoice.xml", "application/xml", 1, sha256, path);
        var envelope = EventEnvelope.of(DocIngestedV1.EVENT_TYPE, 1, "t-1", "corr-" + id, payload);
        var record = new ProducerRecord<>(Topics.DOC_INGESTED, id, codec.encode(envelope));
        record.headers().add(Topics.HEADER_CORRELATION_ID, ("corr-" + id).getBytes(StandardCharsets.UTF_8));
        kafka.send(record).join();
    }

    private EventEnvelope<DocFailedV1> awaitDocFailed(String id) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
        try (var consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.DOC_FAILED));
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (id.equals(r.key())) {
                        return codec.decode(r.value(), DocFailedV1.class);
                    }
                }
            }
        }
        throw new AssertionError("No doc.failed event for " + id);
    }

    private void insertDocument(String id) {
        mongo.insert(new Document("_id", id).append("tenantId", "t-1").append("status", "RECEIVED"), "documents");
    }

    private String documentStatus(String id) {
        return mongo.findOne(query(where("_id").is(id)), Document.class, "documents")
                .getString("status");
    }

    private Document step(String id) {
        return mongo.findOne(query(where("_id").is(id + ":VALIDATE")), Document.class, "processing_steps");
    }

    private static String writeFile(String id, byte[] content) throws Exception {
        Path file = storage.resolve(id);
        Files.write(file, content);
        return file.toString();
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }
}
