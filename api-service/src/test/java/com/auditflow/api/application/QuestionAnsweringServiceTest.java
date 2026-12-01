package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class QuestionAnsweringServiceTest {

    private static final Citation CITATION = new Citation(1, "doc-a", 3, "a.xml", "VAT 22", 0.8, true);

    private final GroundedAnswerPort rag = mock(GroundedAnswerPort.class);
    private final AnswerCache cache = mock(AnswerCache.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final QuestionAnsweringService service = new QuestionAnsweringService(
            rag, cache, audit, Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void missAsksTheModelAndCachesGroundedAnswers() {
        var answer = new GroundedAnswer("42 [1]", List.of(CITATION), "ollama", "qwen3:8b", 10);
        when(cache.lookup("t-1", "how much?")).thenReturn(Optional.empty());
        when(rag.answer("t-1", "how much?")).thenReturn(answer);

        assertThat(service.ask("t-1", "  how much? ")).isSameAs(answer);
        verify(cache).store("t-1", "how much?", answer);
        verifyNoInteractions(audit);
    }

    @Test
    void refusalsAreNotCached() {
        var refusal = new GroundedAnswer("I don't know.", List.of(), "ollama", "qwen3:8b", 10);
        when(cache.lookup(anyString(), anyString())).thenReturn(Optional.empty());
        when(rag.answer("t-1", "q")).thenReturn(refusal);

        service.ask("t-1", "q");

        verify(cache, never()).store(any(), any(), any());
    }

    @Test
    void hitSkipsTheModelAndIsAudited() {
        var cached = new GroundedAnswer("42 [1]", List.of(CITATION), "ollama", "qwen3:8b", 900);
        when(cache.lookup("t-1", "how much?")).thenReturn(Optional.of(cached));

        GroundedAnswer answer = service.ask("t-1", "how much?");

        assertThat(answer.cacheHit()).isTrue();
        assertThat(answer.answer()).isEqualTo("42 [1]");
        assertThat(answer.latencyMs()).isLessThan(900);
        verifyNoInteractions(rag);
        var record = ArgumentCaptor.forClass(AuditRecord.class);
        verify(audit).record(record.capture());
        assertThat(record.getValue().cacheHit()).isTrue();
        assertThat(record.getValue().operation()).isEqualTo("ask");
        assertThat(record.getValue().citedChunkIds()).containsExactly("doc-a#3");
        assertThat(record.getValue().promptSha256()).hasSize(64);
    }

    @Test
    void auditFailureDoesNotFailACacheHit() {
        var cached = new GroundedAnswer("42", List.of(CITATION), "ollama", "m", 1);
        when(cache.lookup("t-1", "q")).thenReturn(Optional.of(cached));
        doThrow(new IllegalStateException("kafka down")).when(audit).record(any());

        assertThat(service.ask("t-1", "q").cacheHit()).isTrue();
    }

    @Test
    void documentsChangedInvalidatesTheTenant() {
        service.documentsChanged("t-1");

        verify(cache).invalidate("t-1");
    }

    @Test
    void rejectsBlankOrTooLongQuestions() {
        assertThatThrownBy(() -> service.ask("t-1", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask("t-1", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask("t-1", "x".repeat(2001))).isInstanceOf(IllegalArgumentException.class);
    }
}
