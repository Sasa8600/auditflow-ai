package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.Topics;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/** Upload → Mongo → Kafka against real brokers (Testcontainers). */
@AutoConfigureMockMvc
class DocumentUploadIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private EventCodec codec;

    @Test
    void uploadStoresDocumentAndPublishesDocIngested() throws Exception {
        byte[] content = ("<FatturaElettronica id='" + UUID.randomUUID() + "'/>").getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "invoice.xml", "application/xml", content);

        String body = mvc.perform(multipart("/api/v1/documents")
                        .file(file)
                        .header("Idempotency-Key", "it-key-1")
                        .header("X-Correlation-Id", "it-corr-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.duplicate").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String documentId = JsonPath.read(body, "$.documentId");

        mvc.perform(get("/api/v1/documents/" + documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length));

        ConsumerRecord<String, String> record = pollOne(documentId);
        var event = codec.decode(record.value(), DocIngestedV1.class);
        assertThat(event.eventType()).isEqualTo("doc.ingested");
        assertThat(event.tenantId()).isEqualTo("t-001");
        assertThat(event.correlationId()).isEqualTo("it-corr-1");
        assertThat(new String(
                        record.headers()
                                .lastHeader(Topics.HEADER_CORRELATION_ID)
                                .value(),
                        StandardCharsets.UTF_8))
                .isEqualTo("it-corr-1");
        assertThat(Files.readAllBytes(Path.of(event.payload().storagePath()))).isEqualTo(content);

        // Same idempotency key → same document, no new event needed
        mvc.perform(multipart("/api/v1/documents").file(file).header("Idempotency-Key", "it-key-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(documentId))
                .andExpect(jsonPath("$.duplicate").value(true));

        // Same content, no key → deduplicated by SHA-256
        mvc.perform(multipart("/api/v1/documents").file(file))
                .andExpect(jsonPath("$.documentId").value(documentId))
                .andExpect(jsonPath("$.duplicate").value(true));

        // Other tenant cannot see it
        mvc.perform(get("/api/v1/documents/" + documentId).header("X-Tenant-Id", "t-other"))
                .andExpect(status().isNotFound());
    }

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }

    private static ConsumerRecord<String, String> pollOne(String key) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
        try (var consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.DOC_INGESTED));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(r.key())) {
                        return r;
                    }
                }
            }
        }
        throw new AssertionError("No doc.ingested event for " + key);
    }
}
