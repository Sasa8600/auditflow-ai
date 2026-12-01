package com.auditflow.worker.adapter.out.llm;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * LLM extraction settings ({@code auditflow.extraction.*}).
 *
 * @param visionModel model used for images and scanned PDFs (must support image input); the text
 *     model is the provider's default chat model
 * @param maxTextChars PDF text sent to the model is cut after this many characters
 * @param minTextChars a PDF with less extractable text is treated as scanned and sent to vision
 * @param maxVisionPages scanned PDF pages rendered as images (first N pages)
 * @param renderDpi resolution for rendering scanned PDF pages
 */
@Validated
@ConfigurationProperties("auditflow.extraction")
public record ExtractionProperties(
        @NotBlank String visionModel,
        @Min(500) int maxTextChars,
        @Min(0) int minTextChars,
        @Min(1) int maxVisionPages,
        @Min(72) int renderDpi) {}
