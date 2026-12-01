package com.auditflow.api.adapter.out.llm.tools;

import dev.toonformat.jtoon.JToon;
import java.lang.reflect.Type;
import org.springframework.ai.tool.execution.DefaultToolCallResultConverter;
import org.springframework.ai.tool.execution.ToolCallResultConverter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tool results as TOON (Token-Oriented Object Notation) instead of JSON. A list of records becomes
 * one header line with the field names and one CSV-like row per item, so the model reads the same
 * data with roughly 30-60% fewer tokens (see {@code ToonTokenBenchmarkTest}). Inputs to the model
 * only: structured output and tool arguments stay JSON (ADR 0011).
 *
 * <p>Falls back to Spring AI's JSON converter if a value cannot be encoded.
 */
public final class ToonResultConverter implements ToolCallResultConverter {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ToolCallResultConverter FALLBACK = new DefaultToolCallResultConverter();

    @Override
    public String convert(Object result, Type returnType) {
        if (returnType == Void.TYPE || result == null) {
            return FALLBACK.convert(result, returnType);
        }
        try {
            return JToon.encodeJson(JSON.writeValueAsString(result));
        } catch (RuntimeException e) {
            return FALLBACK.convert(result, returnType);
        }
    }
}
