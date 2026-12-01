package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.port.out.LlmReply;

/** Assistant answer plus which provider and model produced it. */
public record AssistantResponse(String answer, String provider, String model, long latencyMs) {

    static AssistantResponse from(LlmReply reply) {
        return new AssistantResponse(reply.answer(), reply.provider(), reply.model(), reply.latencyMs());
    }
}
