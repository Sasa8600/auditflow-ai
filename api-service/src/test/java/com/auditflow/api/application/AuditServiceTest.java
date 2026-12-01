package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.AuditLog;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AuditServiceTest {

    private final AuditLog log = mock(AuditLog.class);
    private final AuditService service = new AuditService(log);

    @Test
    void storesAndReadsRecent() {
        AuditRecord r = record("e-1");
        when(log.recent("t-1", 10)).thenReturn(List.of(r));

        service.store(r);

        verify(log).save(r);
        assertThat(service.recent("t-1", 10)).containsExactly(r);
    }

    @Test
    void rejectsOutOfRangeLimit() {
        assertThatThrownBy(() -> service.recent("t-1", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recent("t-1", 201)).isInstanceOf(IllegalArgumentException.class);
    }

    static AuditRecord record(String id) {
        return new AuditRecord(
                id,
                Instant.parse("2026-12-01T10:00:00Z"),
                "t-1",
                "corr-1",
                "ask",
                null,
                null,
                "ollama",
                "qwen3:8b",
                "abc",
                10,
                5,
                120,
                Outcome.OK,
                1,
                false,
                List.of("chunk-1"));
    }
}
