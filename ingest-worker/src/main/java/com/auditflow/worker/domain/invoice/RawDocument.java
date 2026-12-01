package com.auditflow.worker.domain.invoice;

import java.util.Locale;

/**
 * Raw bytes of an uploaded document, as input for an extractor.
 *
 * @param documentId document id
 * @param fileName original file name
 * @param contentType MIME type sent by the client
 * @param content file content
 */
public record RawDocument(String documentId, String fileName, String contentType, byte[] content) {

    /** Lower-case MIME type without parameters, e.g. {@code application/pdf}. */
    public String mimeType() {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String type = semicolon < 0 ? contentType : contentType.substring(0, semicolon);
        return type.trim().toLowerCase(Locale.ROOT);
    }
}
