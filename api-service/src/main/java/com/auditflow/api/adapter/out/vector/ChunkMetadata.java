package com.auditflow.api.adapter.out.vector;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Chunk metadata written by the indexer (ingest-worker): what is exposed to clients and models. */
final class ChunkMetadata {

    /** Internal keys: tenant is never echoed; distance is a Spring AI detail. */
    private static final Set<String> HIDDEN = Set.of("tenantId", "distance");

    private ChunkMetadata() {}

    static int chunkIndex(Map<String, Object> metadata) {
        Object value = metadata.get("chunkIndex");
        if (value instanceof Number n) {
            return n.intValue();
        }
        return value == null ? 0 : Integer.parseInt(value.toString());
    }

    static Map<String, Object> publicFields(Map<String, Object> metadata) {
        Map<String, Object> copy = new HashMap<>();
        metadata.forEach((k, v) -> {
            if (v != null && !HIDDEN.contains(k)) {
                copy.put(k, v);
            }
        });
        return copy;
    }
}
