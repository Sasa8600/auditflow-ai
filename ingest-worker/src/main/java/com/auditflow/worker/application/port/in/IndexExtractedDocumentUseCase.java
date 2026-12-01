package com.auditflow.worker.application.port.in;

import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventEnvelope;

/** Handles one {@code doc.extracted} event: chunk, embed and store the document for retrieval. */
public interface IndexExtractedDocumentUseCase {

    Outcome index(EventEnvelope<DocExtractedV1> event);

    /** What happened to the event. */
    enum Outcome {
        INDEXED,
        ALREADY_DONE
    }
}
