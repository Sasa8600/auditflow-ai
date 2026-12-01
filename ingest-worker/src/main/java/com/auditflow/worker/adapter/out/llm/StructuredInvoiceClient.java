package com.auditflow.worker.adapter.out.llm;

import com.auditflow.worker.application.ExtractionUnavailableException;
import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Shared Spring AI call for both LLM extractors: system prompt from a template file, structured
 * output into {@link LlmInvoice} (native JSON-schema mode where the provider supports it),
 * temperature 0 for repeatable answers, then mapping to the domain.
 */
@Component
class StructuredInvoiceClient {

    /** LLM answers are never fully trusted, even when the model says it is sure. */
    static final double MAX_LLM_CONFIDENCE = 0.95;

    static final double DEFAULT_CONFIDENCE = 0.5;

    private static final Logger log = LoggerFactory.getLogger(StructuredInvoiceClient.class);

    private final ChatClient chatClient;
    private final ExtractionProperties properties;
    private final Resource userTemplate;
    private final Resource visionTemplate;

    StructuredInvoiceClient(
            ChatClient.Builder builder,
            ExtractionProperties properties,
            @Value("classpath:prompts/invoice-extraction-system.st") Resource systemPrompt,
            @Value("classpath:prompts/invoice-extraction-user.st") Resource userTemplate,
            @Value("classpath:prompts/invoice-extraction-vision.st") Resource visionTemplate) {
        this.chatClient = builder.defaultSystem(systemPrompt)
                .defaultOptions(ChatOptions.builder().temperature(0.0))
                .build();
        this.properties = properties;
        this.userTemplate = userTemplate;
        this.visionTemplate = visionTemplate;
    }

    /** Text model: invoice text extracted from a digital PDF. */
    Invoice fromText(String documentId, String fileName, String text) {
        String clipped =
                text.length() > properties.maxTextChars() ? text.substring(0, properties.maxTextChars()) : text;
        return call(
                documentId,
                ExtractionSource.LLM_PDF,
                chatClient
                        .prompt()
                        .user(u -> u.text(userTemplate)
                                .param("fileName", safe(fileName))
                                .param("text", clipped)));
    }

    /** Vision model: photos, scans and rendered PDF pages. */
    Invoice fromImages(String documentId, String fileName, List<Media> images) {
        return call(
                documentId,
                ExtractionSource.LLM_VISION,
                chatClient
                        .prompt()
                        .options(ChatOptions.builder()
                                .model(properties.visionModel())
                                .temperature(0.0))
                        .user(u -> u.text(visionTemplate)
                                .param("fileName", safe(fileName))
                                .media(images.toArray(Media[]::new))));
    }

    private static Invoice call(String documentId, ExtractionSource source, ChatClient.ChatClientRequestSpec request) {
        long start = System.nanoTime();
        ResponseEntity<ChatResponse, LlmInvoice> result;
        try {
            result = request.advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                    .call()
                    .responseEntity(LlmInvoice.class);
        } catch (RuntimeException e) {
            // Connection refused, timeout, or an answer that is not valid JSON: retry with back-off.
            throw new ExtractionUnavailableException(
                    "LLM extraction failed for document " + documentId + ": " + e.getMessage(), e);
        }
        if (result == null || result.entity() == null) {
            throw new InvoiceExtractionException("LLM returned no invoice for document " + documentId, null);
        }
        ChatResponse response = result.response();
        log.info(
                "LLM extracted document {} via {} with model {} in {} ms",
                documentId,
                source,
                response == null || response.getMetadata() == null
                        ? "?"
                        : response.getMetadata().getModel(),
                (System.nanoTime() - start) / 1_000_000);
        return toDomain(result.entity(), source, documentId);
    }

    static Invoice toDomain(LlmInvoice in, ExtractionSource source, String documentId) {
        List<InvoiceLine> lines = new ArrayList<>();
        if (in.lines() != null) {
            int number = 1;
            for (LlmInvoice.LlmLine l : in.lines()) {
                lines.add(new InvoiceLine(
                        number++,
                        l.description(),
                        l.quantity(),
                        l.unitPrice(),
                        l.netAmount(),
                        l.vatRate() == null ? BigDecimal.ZERO : l.vatRate()));
            }
        }
        double confidence = in.confidence() == null ? DEFAULT_CONFIDENCE : in.confidence();
        return new Invoice(
                in.invoiceNumber(),
                null,
                date(in.issueDate(), documentId),
                in.currency() == null ? null : in.currency().trim().toUpperCase(Locale.ROOT),
                party(in.supplier()),
                party(in.customer()),
                lines,
                in.totalNet(),
                in.totalVat(),
                in.totalGross(),
                source,
                Math.max(0, Math.min(MAX_LLM_CONFIDENCE, confidence)));
    }

    private static Party party(LlmInvoice.LlmParty p) {
        if (p == null || p.name() == null) {
            return null;
        }
        String vat = p.vatNumber() == null ? null : p.vatNumber().replaceAll("\\s", "");
        String country = p.country() == null ? null : p.country().trim().toUpperCase(Locale.ROOT);
        if (vat != null && vat.length() > 2 && Character.isLetter(vat.charAt(0)) && Character.isLetter(vat.charAt(1))) {
            country = country == null ? vat.substring(0, 2).toUpperCase(Locale.ROOT) : country;
            vat = vat.substring(2);
        }
        return new Party(p.name(), vat, p.taxCode(), country);
    }

    /** Unparseable date becomes null: Bean Validation then reports it as a finding. */
    private static LocalDate date(String value, String documentId) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            log.warn("Document {}: LLM returned unparseable date '{}'", documentId, value);
            return null;
        }
    }

    private static String safe(String fileName) {
        return fileName == null ? "unknown" : fileName.replaceAll("[{}<>]", "_");
    }
}
