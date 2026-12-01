package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.invoice.RawDocument;

/** Extracts the plain text layer of a document (PDF text); empty when there is none. */
public interface DocumentTextReader {

    boolean supports(RawDocument document);

    String read(RawDocument document);
}
