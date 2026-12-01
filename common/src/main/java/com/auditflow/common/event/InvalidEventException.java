package com.auditflow.common.event;

/** Thrown when an event cannot be parsed. Never retried: the record goes straight to the DLQ. */
public class InvalidEventException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
