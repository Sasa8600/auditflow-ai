package com.auditflow.api.adapter.out.storage;

import com.auditflow.api.application.port.out.FileStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stores files under {@code <root>/<tenantId>/<documentId>}. */
@Component
class LocalFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);

    private final Path root;

    LocalFileStorage(StorageProperties properties) {
        this.root = properties.root().toAbsolutePath().normalize();
    }

    @Override
    public String store(String tenantId, String documentId, byte[] content) {
        Path target = resolve(tenantId, documentId);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
            return target.toString();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store document " + documentId, e);
        }
    }

    @Override
    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(Path.of(storagePath));
        } catch (IOException e) {
            log.warn("Could not delete {}", storagePath, e);
        }
    }

    private Path resolve(String tenantId, String documentId) {
        Path target = root.resolve(tenantId).resolve(documentId).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Invalid tenant or document id");
        }
        return target;
    }
}
