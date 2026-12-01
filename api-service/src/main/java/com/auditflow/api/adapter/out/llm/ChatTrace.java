package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.adapter.out.llm.tools.ToolSupport;
import com.auditflow.api.domain.chat.ChatEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.ai.document.Document;
import reactor.core.publisher.Sinks;

/**
 * Per-request trace shared by tools (via {@code ToolContext}) and the RAG retriever (via the
 * advisor context): which tools ran and which chunks were retrieved. Tool calls are also pushed
 * live to the SSE stream through a sink.
 */
final class ChatTrace implements ToolSupport.ToolListener {

    static final String KEY = "auditflow.trace";

    private final List<String> tools = Collections.synchronizedList(new ArrayList<>());
    private final List<Document> sources = Collections.synchronizedList(new ArrayList<>());
    private final Sinks.Many<ChatEvent> events = Sinks.many().unicast().onBackpressureBuffer();

    @Override
    public void toolCalled(String name, String arguments) {
        tools.add(name);
        events.tryEmitNext(new ChatEvent.ToolCall(name, arguments));
    }

    void retrieved(List<Document> documents) {
        sources.addAll(documents);
    }

    List<String> tools() {
        return List.copyOf(tools);
    }

    List<Document> sources() {
        return List.copyOf(sources);
    }

    Sinks.Many<ChatEvent> events() {
        return events;
    }
}
