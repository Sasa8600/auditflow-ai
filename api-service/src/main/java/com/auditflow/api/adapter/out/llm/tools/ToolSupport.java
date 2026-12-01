package com.auditflow.api.adapter.out.llm.tools;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;

/**
 * Shared helpers for tools. The tenant never comes from the model: it is put into the {@link
 * ToolContext} by the runtime, so a prompt cannot make a tool read another tenant's data.
 */
public final class ToolSupport {

    /** ToolContext key for the tenant id. */
    public static final String TENANT_ID = "auditflow.tenantId";

    /** ToolContext key for an optional listener notified on every tool call. */
    public static final String LISTENER = "auditflow.toolListener";

    private ToolSupport() {}

    /** Notified when a tool runs (agent trace, SSE {@code tool} events). */
    @FunctionalInterface
    public interface ToolListener {
        void toolCalled(String name, String arguments);
    }

    static String tenant(ToolContext context) {
        Object tenant = context == null ? null : context.getContext().get(TENANT_ID);
        if (tenant == null) {
            throw new IllegalStateException("No tenant in tool context");
        }
        return tenant.toString();
    }

    static void called(ToolContext context, String name, Map<String, ?> arguments) {
        if (context != null && context.getContext().get(LISTENER) instanceof ToolListener listener) {
            listener.toolCalled(name, String.valueOf(arguments));
        }
    }

    /** Lenient ISO date: blank → null; models sometimes send {@code "null"} or a bad date. */
    static LocalDate date(String value) {
        if (value == null || value.isBlank() || "null".equalsIgnoreCase(value.strip())) {
            return null;
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Dates must be YYYY-MM-DD, got: " + value, e);
        }
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() || "null".equalsIgnoreCase(value.strip()) ? null : value.strip();
    }
}
