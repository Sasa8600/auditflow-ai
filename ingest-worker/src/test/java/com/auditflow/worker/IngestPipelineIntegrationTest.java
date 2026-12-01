package com.auditflow.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.DocExtractedV1;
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
import org.bson.types.Decimal128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * doc.ingested → validate → extract (FatturaPA) → Mongo + doc.extracted → index (pgvector) +
 * doc.chunked, plus retry and DLQ paths, against real Kafka, MongoDB and Postgres/pgvector. LLM paths
 * are covered by unit tests with a mocked ChatModel; embeddings come from {@link HashingEmbeddingModel}.
 */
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

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @TempDir
    static Path storage;

    @TestConfiguration
    static class OfflineEmbeddings {

        @Bean
        @Primary
        EmbeddingModel hashingEmbeddingModel() {
            return new HashingEmbeddingModel();
        }
    }

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private EventCodec codec;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void fatturaPaIsExtractedStoredAndPublishedAndDuplicateEventIsIgnored() throws Exception {
        String id = UUID.randomUUID().toString();
        byte[] content = fatturaPa();
        String path = writeFile(id, content);
        insertDocument(id);

        send(id, sha256(content), path);
        // The indexer may already have moved the status on to INDEXED.
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(documentStatus(id)).isIn("EXTRACTED", "INDEXED"));

        Document invoice = mongo.findOne(query(where("_id").is(id)), Document.class, "invoices");
        assertThat(invoice.getString("tenantId")).isEqualTo("t-1");
        assertThat(invoice.getString("invoiceNumber")).isEqualTo("2026/0042");
        assertThat(invoice.getString("source")).isEqualTo("FATTURAPA_XML");
        assertThat(invoice.get("totalGross", Decimal128.class).bigDecimalValue())
                .isEqualByComparingTo("1028.00");
        assertThat(invoice.get("supplier", Document.class).getString("vatNumber"))
                .isEqualTo("01234567897");
        assertThat(invoice.getList("lines", Document.class)).hasSize(2);

        EventEnvelope<DocExtractedV1> extracted = awaitEvent(Topics.DOC_EXTRACTED, id, DocExtractedV1.class);
        assertThat(extracted.correlationId()).isEqualTo("corr-" + id);
        assertThat(extracted.payload().invoiceId()).isEqualTo(id);
        assertThat(extracted.payload().source()).isEqualTo("FATTURAPA_XML");
        assertThat(extracted.payload().confidence()).isEqualTo(1.0);
        assertThat(extracted.payload().findings()).isZero();

        // P3: doc.extracted → chunks in pgvector (tenant from metadata) → doc.chunked → INDEXED.
        // Generous timeout: the indexer group joins after the extractor group on a cold broker.
        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(documentStatus(id)).isEqualTo("INDEXED"));
        EventEnvelope<DocChunkedV1> chunked = awaitEvent(Topics.DOC_CHUNKED, id, DocChunkedV1.class);
        assertThat(chunked.payload().chunks()).isPositive();
        assertThat(chunked.payload().dimensions()).isEqualTo(768);
        assertThat(jdbc.sql("SELECT count(*) FROM document_chunk WHERE document_id = ? AND tenant_id = 't-1'")
                        .param(id)
                        .query(Integer.class)
                        .single())
                .isEqualTo(chunked.payload().chunks());
        assertThat(jdbc.sql("SELECT content FROM document_chunk WHERE document_id = ? AND chunk_index = 0")
                        .param(id)
                        .query(String.class)
                        .single())
                .contains("Invoice 2026/0042");
        assertThat(step(id, "INDEX").getString("status")).isEqualTo("DONE");

        send(id, sha256(content), path); // redelivery / duplicate
        Thread.sleep(1500);
        assertThat(step(id, "VALIDATE").getInteger("attempts")).isEqualTo(1);
        Document extract = step(id, "EXTRACT");
        assertThat(extract.getString("status")).isEqualTo("DONE");
        assertThat(extract.getInteger("attempts")).isEqualTo(1);
    }

    @Test
    void wrongTotalsBecomeFindings() throws Exception {
        String id = UUID.randomUUID().toString();
        byte[] content = new String(fatturaPa(), StandardCharsets.UTF_8)
                .replace("<Imposta>176.00</Imposta>", "<Imposta>170.00</Imposta>")
                .getBytes(StandardCharsets.UTF_8);
        String path = writeFile(id, content);
        insertDocument(id);

        send(id, sha256(content), path);

        EventEnvelope<DocExtractedV1> extracted = awaitEvent(Topics.DOC_EXTRACTED, id, DocExtractedV1.class);
        assertThat(extracted.payload().highFindings()).isEqualTo(1);
        assertThat(extracted.payload().confidence()).isLessThan(1.0);
        List<Document> findings = mongo.find(query(where("documentId").is(id)), Document.class, "compliance_findings");
        assertThat(findings).extracting(d -> d.getString("ruleId")).contains("VAT_TOTAL_MISMATCH");
    }

    @Test
    void xmlThatIsNotAnInvoiceGoesStraightToDlqAtExtractStep() throws Exception {
        String id = UUID.randomUUID().toString();
        byte[] content = "<Order/>".getBytes(StandardCharsets.UTF_8);
        String path = writeFile(id, content);
        insertDocument(id);

        send(id, sha256(content), path);

        EventEnvelope<DocFailedV1> failed = awaitDocFailed(id);
        assertThat(failed.payload().step()).isEqualTo("EXTRACT");
        assertThat(failed.payload().errorType()).isEqualTo("InvoiceExtractionException");
        assertThat(failed.payload().attempts()).isEqualTo(1);
        assertThat(documentStatus(id)).isEqualTo("FAILED");
        assertThat(step(id, "VALIDATE").getString("status")).isEqualTo("DONE");
        assertThat(step(id, "EXTRACT").getString("status")).isEqualTo("FAILED");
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
        assertThat(failed.payload().step()).isEqualTo("VALIDATE");
        assertThat(step(id, "VALIDATE").getString("status")).isEqualTo("FAILED");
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
        return awaitEvent(Topics.DOC_FAILED, id, DocFailedV1.class);
    }

    private <T> EventEnvelope<T> awaitEvent(String topic, String id, Class<T> type) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
        try (var consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (id.equals(r.key())) {
                        return codec.decode(r.value(), type);
                    }
                }
            }
        }
        throw new AssertionError("No " + topic + " event for " + id);
    }

    private void insertDocument(String id) {
        mongo.insert(new Document("_id", id).append("tenantId", "t-1").append("status", "RECEIVED"), "documents");
    }

    private String documentStatus(String id) {
        return mongo.findOne(query(where("_id").is(id)), Document.class, "documents")
                .getString("status");
    }

    private Document step(String id, String step) {
        return mongo.findOne(query(where("_id").is(id + ":" + step)), Document.class, "processing_steps");
    }

    private static byte[] fatturaPa() throws Exception {
        try (var in = IngestPipelineIntegrationTest.class.getResourceAsStream("/invoices/IT01234567897_FPR01.xml")) {
            return in.readAllBytes();
        }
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
