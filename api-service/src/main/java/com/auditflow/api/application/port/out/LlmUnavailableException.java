package com.auditflow.api.application.port.out;

/** The chat model could not be reached or failed. */
public class LlmUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
