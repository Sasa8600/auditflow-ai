package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.AnswerJudge;
import com.auditflow.api.application.port.out.EvalRunStore;
import com.auditflow.api.application.port.out.GoldenSet;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.eval.EvalCase;
import com.auditflow.api.domain.eval.EvalRun;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EvaluationServiceTest {

    private final GoldenSet goldenSet = () -> List.of(
            new EvalCase("vat", "IVA della 2026/0042?", AgentType.DOCUMENT_QA, true, List.of("178", "Studio Rossi")),
            new EvalCase("spend", "Quanto abbiamo speso?", AgentType.SPEND_ANALYST, false, List.of()),
            new EvalCase("broken", "boom", AgentType.DOCUMENT_QA, true, List.of("1")));
    private final IntentClassifier classifier = mock(IntentClassifier.class);
    private final GroundedAnswerPort rag = mock(GroundedAnswerPort.class);
    private final AnswerJudge judge = mock(AnswerJudge.class);
    private final EvalRunStore store = mock(EvalRunStore.class);
    private final EvaluationService service =
            new EvaluationService(goldenSet, classifier, rag, judge, store, Clock.systemUTC(), "ollama");

    @Test
    void scoresRoutingFactsCitationsAndJudge() {
        when(classifier.classify("IVA della 2026/0042?")).thenReturn(AgentType.DOCUMENT_QA);
        when(classifier.classify("Quanto abbiamo speso?")).thenThrow(new IllegalStateException("model down"));
        when(classifier.classify("boom")).thenReturn(AgentType.DOCUMENT_QA);
        when(rag.answer("t-1", "IVA della 2026/0042?"))
                .thenReturn(new GroundedAnswer(
                        "L'IVA è 178,00 € [1].",
                        List.of(new Citation(1, "d", 0, "a.xml", "s", 0.1, true)),
                        "ollama",
                        "qwen3:8b",
                        900));
        when(rag.answer("t-1", "boom")).thenThrow(new IllegalStateException("timeout"));
        when(judge.judge(anyString(), anyString(), anyString())).thenReturn(new AnswerJudge.Judgement(true, false));

        EvalRun run = service.run("t-1", true);

        assertThat(run.model()).isEqualTo("qwen3:8b");
        assertThat(run.judged()).isTrue();
        assertThat(run.results()).hasSize(3);
        var vat = run.results().getFirst();
        assertThat(vat.routedCorrectly()).isTrue();
        assertThat(vat.factRecall()).isEqualTo(0.5);
        assertThat(vat.cited()).isTrue();
        assertThat(vat.relevant()).isTrue();
        assertThat(vat.grounded()).isFalse();
        assertThat(run.results().get(1).routedAgent()).isNull();
        assertThat(run.results().get(2).error()).isEqualTo("timeout");
        assertThat(run.scores().routingAccuracy()).isEqualTo(2 / 3.0);
        assertThat(run.scores().factRecall()).isEqualTo(0.25);
        verify(store).save(run);
    }

    @Test
    void withoutJudgeNoJudgeCalls() {
        when(classifier.classify(any())).thenReturn(AgentType.DOCUMENT_QA);
        when(rag.answer(any(), any())).thenReturn(new GroundedAnswer("no", List.of(), "ollama", "m", 1));

        EvalRun run = service.run("t-1", false);

        verify(judge, never()).judge(any(), any(), any());
        assertThat(run.scores().relevancyRate()).isNull();
        assertThat(run.scores().citationRate()).isZero();
    }

    @Test
    void latestDelegates() {
        when(store.latest("t-1")).thenReturn(Optional.empty());

        assertThat(service.latest("t-1")).isEmpty();
    }

    @Test
    void emptyFactListIsFullRecall() {
        assertThat(EvaluationService.factRecall(List.of(), "anything")).isEqualTo(1.0);
    }
}
