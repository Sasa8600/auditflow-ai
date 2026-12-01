package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.QuestionAnsweringService;
import com.auditflow.api.application.port.in.AskQuestionUseCase;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One-shot question over the tenant's documents (RAG). Conversations and agents come with P4. */
@RestController
@RequestMapping("/api/v1/ask")
@Tag(name = "Ask")
class AskController {

    private final AskQuestionUseCase ask;
    private final UploadProperties upload;

    AskController(AskQuestionUseCase ask, UploadProperties upload) {
        this.ask = ask;
        this.upload = upload;
    }

    @Operation(summary = "Answer a question from your documents only, with [n] citations")
    @PostMapping
    Response ask(@Valid @RequestBody Request request) {
        return Response.from(ask.ask(upload.defaultTenant(), request.question()));
    }

    record Request(
            @NotBlank @Size(max = QuestionAnsweringService.MAX_QUESTION_CHARS)
            String question) {}

    record Response(String answer, List<Citation> citations, String provider, String model, long latencyMs) {

        static Response from(GroundedAnswer a) {
            return new Response(a.answer(), a.citations(), a.provider(), a.model(), a.latencyMs());
        }
    }
}
