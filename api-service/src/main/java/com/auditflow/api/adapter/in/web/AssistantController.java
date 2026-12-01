package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.port.in.AskAssistantUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** P1 hello-world for the ChatClient and the provider switch. Replaced by {@code /chat} in P4. */
@Validated
@RestController
@RequestMapping("/api/v1/assistant")
@Tag(name = "Assistant")
class AssistantController {

    private final AskAssistantUseCase assistant;

    AssistantController(AskAssistantUseCase assistant) {
        this.assistant = assistant;
    }

    @Operation(summary = "Ask the configured chat model a question; shows which provider answered")
    @GetMapping("/hello")
    AssistantResponse hello(
            @RequestParam(defaultValue = "Say hello and tell me which model you are.") @NotBlank @Size(max = 2000)
                    String message) {
        return AssistantResponse.from(assistant.ask(message));
    }
}
