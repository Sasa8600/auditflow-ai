package com.auditflow.api.domain;

/** Lifecycle of an uploaded document. See docs/data-model.md. */
public enum DocumentStatus {
    RECEIVED,
    VALIDATED,
    EXTRACTED,
    INDEXED,
    FAILED
}
