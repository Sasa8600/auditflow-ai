package com.auditflow.api.application.port.out;

/** Stores raw file bytes. P1: local disk; later: object storage. */
public interface FileStorage {

    /** Stores the content and returns the storage path. */
    String store(String tenantId, String documentId, byte[] content);

    /** Best-effort delete, used for compensation. */
    void delete(String storagePath);
}
