package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.ConversationNotFoundException;
import com.auditflow.api.application.DocumentNotFoundException;
import com.auditflow.api.application.InvalidUploadException;
import com.auditflow.api.application.InvoiceNotFoundException;
import com.auditflow.api.application.port.out.EventPublishException;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Maps errors to RFC 9457 {@code application/problem+json}. */
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String TYPE_BASE = "https://auditflow.dev/problems/";

    @ExceptionHandler(DocumentNotFoundException.class)
    ProblemDetail notFound(DocumentNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "document-not-found", e.getMessage());
    }

    @ExceptionHandler(ConversationNotFoundException.class)
    ProblemDetail conversationNotFound(ConversationNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "conversation-not-found", e.getMessage());
    }

    @ExceptionHandler(InvoiceNotFoundException.class)
    ProblemDetail invoiceNotFound(InvoiceNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "invoice-not-found", e.getMessage());
    }

    @ExceptionHandler(InvalidUploadException.class)
    ProblemDetail invalidUpload(InvalidUploadException e) {
        return switch (e.reason()) {
            case EMPTY_FILE -> problem(HttpStatus.BAD_REQUEST, "empty-file", e.getMessage());
            case UNSUPPORTED_MEDIA_TYPE ->
                problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "unsupported-media-type", e.getMessage());
        };
    }

    @ExceptionHandler({ConstraintViolationException.class, IllegalArgumentException.class})
    ProblemDetail badRequest(RuntimeException e) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-request", e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail tooLarge(MaxUploadSizeExceededException e) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "file-too-large", "File exceeds the maximum upload size");
    }

    @ExceptionHandler(EventPublishException.class)
    ProblemDetail publishFailed(EventPublishException e) {
        log.error("Event publishing failed", e);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "event-bus-unavailable", "Document not accepted, please retry");
    }

    @ExceptionHandler(LlmUnavailableException.class)
    ProblemDetail llmUnavailable(LlmUnavailableException e) {
        log.error("LLM call failed", e);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "llm-unavailable", "The chat model is not reachable");
    }

    private static ProblemDetail problem(HttpStatus status, String type, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_BASE + type));
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null) {
            problem.setProperty("correlationId", correlationId);
        }
        return problem;
    }
}
