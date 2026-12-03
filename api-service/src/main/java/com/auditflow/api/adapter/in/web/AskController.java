package com.auditflow.api.adapter.in.web;

import com.auditflow.api.adapter.in.web.tenant.CurrentTenant;
import com.auditflow.api.application.QuestionAnsweringService;
import com.auditflow.api.application.port.in.AskQuestionUseCase;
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

    AskController(AskQuestionUseCase ask) {
        this.ask = ask;
    }

    @Operation(summary = "Answer a question from your documents only, with [n] citations")
    @PostMapping
    Response ask(@CurrentTenant String tenantId, @Valid @RequestBody Request request) {
        return Response.from(ask.ask(tenantId, request.question()));
    }

    record Request(
            @NotBlank @Size(max = QuestionAnsweringService.MAX_QUESTION_CHARS)
            String question) {}

    record Response(
            String answer, List<Citation> citations, String provider, String model, long latencyMs, boolean cacheHit) {

        static Response from(GroundedAnswer a) {
            return new Response(a.answer(), a.citations(), a.provider(), a.model(), a.latencyMs(), a.cacheHit());
        }
    }
}
