package com.auditflow.api.adapter.out.metrics;

import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.domain.audit.AuditRecord;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Decorator: turns every audit record into Micrometer metrics, then forwards it to Kafka. One
 * source of truth for "what happened" feeds both the audit trail and the dashboards (calls by
 * outcome, cache hit ratio, tokens, PII redactions, latency percentiles).
 */
@Primary
@Component
class MeteredAuditTrail implements AuditTrail {

    private final AuditTrail delegate;
    private final MeterRegistry registry;

    MeteredAuditTrail(@Qualifier("kafkaAuditTrail") AuditTrail delegate, MeterRegistry registry) {
        this.delegate = delegate;
        this.registry = registry;
    }

    @Override
    public void record(AuditRecord r) {
        String operation = r.operation() == null ? "unknown" : r.operation();
        String cacheHit = String.valueOf(r.cacheHit());
        Counter.builder("auditflow.ai.calls")
                .description("Model calls and cache hits by outcome")
                .tag("operation", operation)
                .tag("outcome", r.outcome().name())
                .tag("provider", String.valueOf(r.provider()))
                .tag("cache_hit", cacheHit)
                .register(registry)
                .increment();
        Timer.builder("auditflow.ai.latency")
                .description("Latency of model calls and cache hits")
                .tag("operation", operation)
                .tag("cache_hit", cacheHit)
                .publishPercentileHistogram()
                .register(registry)
                .record(Duration.ofMillis(r.latencyMs()));
        tokens("prompt", operation, r.promptTokens());
        tokens("completion", operation, r.completionTokens());
        if (r.piiRedactions() > 0) {
            Counter.builder("auditflow.ai.pii.redactions")
                    .description("Personal-data values masked before a model call")
                    .tag("operation", operation)
                    .register(registry)
                    .increment(r.piiRedactions());
        }
        delegate.record(r);
    }

    private void tokens(String type, String operation, Integer count) {
        if (count != null && count > 0) {
            Counter.builder("auditflow.ai.tokens")
                    .description("Tokens reported by the provider")
                    .tag("type", type)
                    .tag("operation", operation)
                    .register(registry)
                    .increment(count);
        }
    }
}
