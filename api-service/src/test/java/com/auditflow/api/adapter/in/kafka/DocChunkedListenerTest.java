package com.auditflow.api.adapter.in.kafka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.auditflow.api.application.port.in.InvalidateAnswersUseCase;
import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DocChunkedListenerTest {

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());
    private final InvalidateAnswersUseCase answers = mock(InvalidateAnswersUseCase.class);
    private final DocChunkedListener listener = new DocChunkedListener(codec, answers);

    @Test
    void invalidatesTheTenantOfTheIndexedDocument() {
        var event = EventEnvelope.of(
                DocChunkedV1.EVENT_TYPE, 1, "t-9", "c", new DocChunkedV1("doc-1", 4, "nomic-embed-text", 768));

        listener.onMessage(new ConsumerRecord<>(Topics.DOC_CHUNKED, 0, 0L, "doc-1", codec.encode(event)));

        verify(answers).documentsChanged("t-9");
    }

    @Test
    void skipsMalformedEvents() {
        listener.onMessage(new ConsumerRecord<>(Topics.DOC_CHUNKED, 0, 0L, "doc-1", "{oops"));

        verify(answers, never()).documentsChanged(any());
    }
}
