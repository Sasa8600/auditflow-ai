package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.ChatService;
import com.auditflow.api.application.port.in.ChatUseCase;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.chat.ChatMessage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * Multi-turn chat with routed agents over Server-Sent Events ({@code meta}, {@code token}, {@code
 * tool}, {@code final}, {@code error}), plus conversation history and GDPR delete.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Chat")
class ChatController {

    private final ChatUseCase chat;
    private final UploadProperties upload;

    ChatController(ChatUseCase chat, UploadProperties upload) {
        this.chat = chat;
        this.upload = upload;
    }

    @Operation(summary = "Chat with the agents; streams tokens, tool calls and a final answer with citations")
    @PostMapping(path = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<ServerSentEvent<Object>> chat(@Valid @RequestBody Request request) {
        return chat.chat(upload.defaultTenant(), request.conversationId(), request.message())
                .map(ChatController::toSse);
    }

    @Operation(summary = "Messages of a conversation")
    @GetMapping("/conversations/{id}")
    List<ChatMessage> history(@PathVariable String id) {
        return chat.history(upload.defaultTenant(), id);
    }

    @Operation(summary = "Delete a conversation and its memory (GDPR)")
    @DeleteMapping("/conversations/{id}")
    ResponseEntity<Void> delete(@PathVariable String id) {
        chat.delete(upload.defaultTenant(), id);
        return ResponseEntity.noContent().build();
    }

    static ServerSentEvent<Object> toSse(ChatEvent event) {
        return switch (event) {
            case ChatEvent.Started s -> sse("meta", s);
            case ChatEvent.Token t -> sse("token", Map.of("t", t.text()));
            case ChatEvent.ToolCall c -> sse("tool", c);
            case ChatEvent.Completed c -> sse("final", c);
            case ChatEvent.Failed f -> sse("error", f);
        };
    }

    private static ServerSentEvent<Object> sse(String name, Object data) {
        return ServerSentEvent.builder(data).event(name).build();
    }

    record Request(
            String conversationId,

            @NotBlank @Size(max = ChatService.MAX_MESSAGE_CHARS)
            String message) {}
}
