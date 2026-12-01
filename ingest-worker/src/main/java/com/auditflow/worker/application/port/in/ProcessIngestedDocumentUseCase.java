package com.auditflow.worker.application.port.in;

import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventEnvelope;

/** Handles one {@code doc.ingested} event. Must be idempotent: Kafka delivers at least once. */
public interface ProcessIngestedDocumentUseCase {

    Outcome process(EventEnvelope<DocIngestedV1> event);

    /** What happened to the event. */
    enum Outcome {
        VALIDATED,
        ALREADY_DONE
    }
}
