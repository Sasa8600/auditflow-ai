package com.auditflow.api.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.DocumentNotFoundException;
import com.auditflow.api.application.InvalidUploadException;
import com.auditflow.api.application.port.in.AskAssistantUseCase;
import com.auditflow.api.application.port.in.GetDocumentUseCase;
import com.auditflow.api.application.port.in.UploadDocumentUseCase;
import com.auditflow.api.application.port.in.UploadResult;
import com.auditflow.api.application.port.out.EventPublishException;
import com.auditflow.api.application.port.out.LlmReply;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.Document;
import com.auditflow.api.domain.DocumentStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import(SecurityConfig.class)
@WebMvcTest(controllers = {DocumentController.class, AssistantController.class})
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class DocumentControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UploadDocumentUseCase upload;

    @MockitoBean
    private GetDocumentUseCase getDocument;

    @MockitoBean
    private AskAssistantUseCase assistant;

    private final MockMultipartFile file =
            new MockMultipartFile("file", "invoice.xml", "application/xml", "<x/>".getBytes());

    @Test
    void uploadReturnsAcceptedWithLocationAndEchoesCorrelationId() throws Exception {
        when(upload.upload(argThat(c -> c.tenantId().equals("t-default")
                        && "k-1".equals(c.idempotencyKey())
                        && "corr-123".equals(c.correlationId()))))
                .thenReturn(new UploadResult("doc-1", DocumentStatus.RECEIVED, false));

        mvc.perform(multipart("/api/v1/documents")
                        .file(file)
                        .header("Idempotency-Key", "k-1")
                        .header(CorrelationIdFilter.HEADER, "corr-123"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/documents/doc-1"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, "corr-123"))
                .andExpect(jsonPath("$.documentId").value("doc-1"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.duplicate").value(false));
    }

    @Test
    void uploadUsesTenantHeaderAndGeneratesCorrelationId() throws Exception {
        when(upload.upload(argThat(c -> c.tenantId().equals("t-9") && c.correlationId() != null)))
                .thenReturn(new UploadResult("doc-2", DocumentStatus.RECEIVED, true));

        mvc.perform(multipart("/api/v1/documents").file(file).header("X-Tenant-Id", "t-9"))
                .andExpect(status().isAccepted())
                .andExpect(header().exists(CorrelationIdFilter.HEADER))
                .andExpect(jsonPath("$.duplicate").value(true));
    }

    @Test
    void tooLongTenantHeaderIsBadRequest() throws Exception {
        mvc.perform(multipart("/api/v1/documents").file(file).header("X-Tenant-Id", "t".repeat(65)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedMediaTypeIsProblemDetail() throws Exception {
        when(upload.upload(any()))
                .thenThrow(new InvalidUploadException(InvalidUploadException.Reason.UNSUPPORTED_MEDIA_TYPE, "nope"));

        mvc.perform(multipart("/api/v1/documents").file(file))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.type").value("https://auditflow.dev/problems/unsupported-media-type"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void emptyFileIsBadRequest() throws Exception {
        when(upload.upload(any()))
                .thenThrow(new InvalidUploadException(InvalidUploadException.Reason.EMPTY_FILE, "empty"));

        mvc.perform(multipart("/api/v1/documents").file(file)).andExpect(status().isBadRequest());
    }

    @Test
    void kafkaDownIsServiceUnavailable() throws Exception {
        when(upload.upload(any())).thenThrow(new EventPublishException("down", null));

        mvc.perform(multipart("/api/v1/documents").file(file))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("https://auditflow.dev/problems/event-bus-unavailable"));
    }

    @Test
    void getReturnsDocument() throws Exception {
        var doc = Document.received(
                "doc-1", "t-default", "invoice.xml", "application/xml", 4, "abc", "/secret/path", "k", Instant.EPOCH);
        when(getDocument.get("t-default", "doc-1")).thenReturn(doc);

        mvc.perform(get("/api/v1/documents/doc-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value("doc-1"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.storagePath").doesNotExist());
    }

    @Test
    void getMissingIsNotFound() throws Exception {
        when(getDocument.get("t-default", "nope")).thenThrow(new DocumentNotFoundException("nope"));

        mvc.perform(get("/api/v1/documents/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Document nope not found"));
    }

    @Test
    void assistantReturnsProviderAndModel() throws Exception {
        when(assistant.ask("ciao")).thenReturn(new LlmReply("Ciao!", "ollama", "qwen3:8b", 12));

        mvc.perform(get("/api/v1/assistant/hello").param("message", "ciao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Ciao!"))
                .andExpect(jsonPath("$.provider").value("ollama"))
                .andExpect(jsonPath("$.model").value("qwen3:8b"));
    }

    @Test
    void assistantDownIsServiceUnavailable() throws Exception {
        when(assistant.ask(any())).thenThrow(new LlmUnavailableException("down", null));

        mvc.perform(get("/api/v1/assistant/hello")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void assistantRejectsBlankMessage() throws Exception {
        when(assistant.ask(" ")).thenThrow(new IllegalArgumentException("blank"));

        mvc.perform(get("/api/v1/assistant/hello").param("message", " ")).andExpect(status().isBadRequest());
    }
}
