package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuestionAnsweringServiceTest {

    private final GroundedAnswerPort rag = mock(GroundedAnswerPort.class);
    private final QuestionAnsweringService service = new QuestionAnsweringService(rag);

    @Test
    void stripsAndDelegates() {
        var answer = new GroundedAnswer("42 [1]", List.of(), "ollama", "qwen3:8b", 10);
        when(rag.answer("t-1", "how much?")).thenReturn(answer);

        assertThat(service.ask("t-1", "  how much? ")).isSameAs(answer);
    }

    @Test
    void rejectsBlankOrTooLongQuestions() {
        assertThatThrownBy(() -> service.ask("t-1", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask("t-1", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask("t-1", "x".repeat(2001))).isInstanceOf(IllegalArgumentException.class);
    }
}
