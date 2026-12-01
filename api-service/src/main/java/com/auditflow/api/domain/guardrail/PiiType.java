package com.auditflow.api.domain.guardrail;

/** Personal data the redactor masks before a prompt leaves the machine. */
public enum PiiType {
    EMAIL,
    IBAN,
    PAYMENT_CARD,
    CODICE_FISCALE,
    PHONE;

    /** Placeholder written in place of the value, e.g. {@code [EMAIL]}. */
    public String placeholder() {
        return "[" + name() + "]";
    }
}
