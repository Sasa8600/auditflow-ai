package com.auditflow.api.adapter.out.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeteredAuditTrailTest {

    private final AuditTrail kafka = mock(AuditTrail.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MeteredAuditTrail trail = new MeteredAuditTrail(kafka, registry);

    @Test
    void countsCallsTokensRedactionsAndLatencyThenForwards() {
        AuditRecord r = record(Outcome.OK, false, 120, 30, 2);
        trail.record(r);
        trail.record(record(Outcome.OK, true, null, null, 0));
        trail.record(record(Outcome.BLOCKED, false, null, null, 0));

        verify(kafka).record(r);
        assertThat(registry.get("auditflow.ai.calls")
                        .tag("cache_hit", "true")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(registry.get("auditflow.ai.calls")
                        .tag("outcome", "BLOCKED")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(registry.get("auditflow.ai.tokens")
                        .tag("type", "prompt")
                        .counter()
                        .count())
                .isEqualTo(120);
        assertThat(registry.get("auditflow.ai.tokens")
                        .tag("type", "completion")
                        .counter()
                        .count())
                .isEqualTo(30);
        assertThat(registry.get("auditflow.ai.pii.redactions").counter().count())
                .isEqualTo(2);
        assertThat(registry.get("auditflow.ai.latency").timers()).hasSize(2);
    }

    private static AuditRecord record(Outcome outcome, boolean cacheHit, Integer prompt, Integer completion, int pii) {
        return new AuditRecord(
                "id",
                Instant.now(),
                "t-1",
                null,
                "ask",
                null,
                null,
                "ollama",
                "m",
                "h",
                prompt,
                completion,
                50,
                outcome,
                pii,
                cacheHit,
                List.of());
    }
}
