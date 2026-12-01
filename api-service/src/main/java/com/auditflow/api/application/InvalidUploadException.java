package com.auditflow.api.application;

/** The upload is rejected before anything is stored. */
public class InvalidUploadException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final Reason reason;

    public InvalidUploadException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /** Why the upload was rejected. */
    public enum Reason {
        EMPTY_FILE,
        UNSUPPORTED_MEDIA_TYPE
    }
}
