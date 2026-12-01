package com.auditflow.api.application.port.out;

/** The event could not be published; the caller may retry. */
public class EventPublishException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EventPublishException(String message, Throwable cause) {
        super(message, cause);
    }
}
