package com.auditflow.worker.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.worker.application.ExtractionUnavailableException;
import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

class LlmExtractorsTest {

    static final String JSON = """
            {"invoiceNumber":"F-17","issueDate":"2026-11-20","currency":"eur",
             "supplier":{"name":"Rossi Srl","vatNumber":"IT 01234567897","taxCode":null,"country":null},
             "customer":{"name":"Bianchi SpA","vatNumber":"09876543217","taxCode":null,"country":"it"},
             "lines":[{"description":"Consulenza","quantity":2,"unitPrice":100,"netAmount":200.00,"vatRate":22},
                      {"description":"Esente","quantity":null,"unitPrice":10,"netAmount":10.00,"vatRate":null}],
             "totalNet":210.00,"totalVat":44.00,"totalGross":254.00,"confidence":0.99}
            """;

    static final ExtractionProperties PROPS = new ExtractionProperties("qwen2.5vl:7b", 500, 40, 2, 72);

    private final ChatModel chatModel = mock(ChatModel.class);
    private final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
    private StructuredInvoiceClient client;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        client = new StructuredInvoiceClient(
                ChatClient.builder(chatModel),
                PROPS,
                new ClassPathResource("prompts/invoice-extraction-system.st"),
                new ClassPathResource("prompts/invoice-extraction-user.st"),
                new ClassPathResource("prompts/invoice-extraction-vision.st"));
    }

    @Test
    void digitalPdfGoesThroughTextModelAndMapsToDomain() throws IOException {
        answer(JSON);
        var extractor = new LlmPdfInvoiceExtractor(client, PROPS);
        RawDocument pdf = new RawDocument(
                "doc-1",
                "f17.pdf",
                "application/pdf",
                pdf("Fattura F-17 Rossi Srl, Consulenza 200,00 IVA 22%, totale 254,00"));

        assertThat(extractor.supports(pdf)).isTrue();
        Invoice invoice = extractor.extract(pdf);

        assertThat(invoice.source()).isEqualTo(ExtractionSource.LLM_PDF);
        assertThat(invoice.invoiceNumber()).isEqualTo("F-17");
        assertThat(invoice.issueDate()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(invoice.currency()).isEqualTo("EUR");
        assertThat(invoice.supplier().vatNumber()).isEqualTo("01234567897");
        assertThat(invoice.supplier().country()).isEqualTo("IT");
        assertThat(invoice.customer().country()).isEqualTo("IT");
        assertThat(invoice.lines()).hasSize(2);
        assertThat(invoice.lines().get(1).lineNumber()).isEqualTo(2);
        assertThat(invoice.lines().get(1).vatRate()).isZero();
        assertThat(invoice.totalGross()).isEqualByComparingTo("254.00");
        assertThat(invoice.confidence()).isEqualTo(StructuredInvoiceClient.MAX_LLM_CONFIDENCE);

        Prompt sent = prompt.getValue();
        assertThat(sent.getSystemMessage().getText()).contains("Never invent");
        assertThat(sent.getUserMessage().getText()).contains("Fattura F-17").contains("f17.pdf");
        assertThat(sent.getOptions().getTemperature()).isZero();
    }

    @Test
    void scannedPdfIsRenderedAndSentToVisionModel() throws IOException {
        answer(JSON);
        var extractor = new LlmPdfInvoiceExtractor(client, PROPS);

        Invoice invoice = extractor.extract(new RawDocument("doc-2", "scan.pdf", "application/pdf", pdf(null)));

        assertThat(invoice.source()).isEqualTo(ExtractionSource.LLM_VISION);
        assertThat(prompt.getValue().getOptions().getModel()).isEqualTo("qwen2.5vl:7b");
        UserMessage user = prompt.getValue().getUserMessage();
        assertThat(user.getMedia()).hasSize(1);
        assertThat(user.getMedia().get(0).getMimeType().toString()).isEqualTo("image/png");
    }

    @Test
    void imageGoesToVisionModel() {
        answer(JSON);
        var extractor = new LlmImageInvoiceExtractor(client);
        var image = new RawDocument("doc-3", "photo.jpg", "image/jpeg", new byte[] {1, 2, 3});

        assertThat(extractor.supports(image)).isTrue();
        assertThat(extractor.supports(new RawDocument("d", "a.gif", "image/gif", new byte[0])))
                .isFalse();
        assertThat(extractor.extract(image).source()).isEqualTo(ExtractionSource.LLM_VISION);
        assertThat(prompt.getValue().getUserMessage().getMedia()).hasSize(1);
    }

    @Test
    void partialAnswerKeepsNullsForValidation() {
        answer("{\"invoiceNumber\":null,\"issueDate\":\"20/11/2026\",\"supplier\":{\"name\":null},\"lines\":null}");

        Invoice invoice = client.fromText("doc-4", null, "x".repeat(600));

        assertThat(invoice.invoiceNumber()).isNull();
        assertThat(invoice.issueDate()).isNull();
        assertThat(invoice.supplier()).isNull();
        assertThat(invoice.lines()).isEmpty();
        assertThat(invoice.confidence()).isEqualTo(StructuredInvoiceClient.DEFAULT_CONFIDENCE);
        assertThat(prompt.getValue().getUserMessage().getText()).doesNotContain("x".repeat(501));
    }

    @Test
    void modelFailureIsRetryable() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("connection refused"));

        assertThatThrownBy(() -> client.fromText("doc-5", "a.pdf", "text"))
                .isInstanceOf(ExtractionUnavailableException.class)
                .hasMessageContaining("doc-5");
    }

    @Test
    void notJsonIsRetryable() {
        answer("Sorry, I cannot read this invoice.");

        assertThatThrownBy(() -> client.fromText("doc-6", "a.pdf", "text"))
                .isInstanceOf(ExtractionUnavailableException.class);
    }

    @Test
    void corruptPdfIsNotRetryable() {
        var extractor = new LlmPdfInvoiceExtractor(client, PROPS);
        var bad = new RawDocument("doc-7", "bad.pdf", "application/pdf", "not a pdf".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> extractor.extract(bad)).isInstanceOf(InvoiceExtractionException.class);
    }

    private void answer(String json) {
        var response = new ChatResponse(
                List.of(new Generation(new AssistantMessage(json))),
                ChatResponseMetadata.builder().model("qwen3:8b").build());
        when(chatModel.call(prompt.capture())).thenReturn(response);
    }

    /** One-page PDF; {@code text == null} gives a page without a text layer, like a scan. */
    static byte[] pdf(String text) throws IOException {
        try (var document = new PDDocument()) {
            var page = new PDPage();
            document.addPage(page);
            if (text != null) {
                try (var content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(50, 700);
                    content.showText(text);
                    content.endText();
                }
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
