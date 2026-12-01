package com.auditflow.api.domain.chat;

import com.auditflow.api.domain.search.Citation;
import java.util.List;

/** Events streamed to the client while an agent answers (SSE {@code event:} names in brackets). */
public sealed interface ChatEvent {

    /** [{@code meta}] Conversation and chosen agent, always first. */
    record Started(String conversationId, AgentType agent) implements ChatEvent {}

    /** [{@code token}] A piece of the answer. */
    record Token(String text) implements ChatEvent {}

    /** [{@code tool}] The agent called a tool. */
    record ToolCall(String name, String arguments) implements ChatEvent {}

    /** [{@code final}] Full answer, sources and tools used, always last on success. */
    record Completed(
            String conversationId, AgentType agent, String answer, List<Citation> citations, List<String> tools)
            implements ChatEvent {

        public Completed {
            citations = citations == null ? List.of() : List.copyOf(citations);
            tools = tools == null ? List.of() : List.copyOf(tools);
        }
    }

    /** [{@code error}] The answer could not be completed. */
    record Failed(String message) implements ChatEvent {}
}
