package com.auditflow.worker.adapter.out.storage;

import com.auditflow.worker.application.RawFileMissingException;
import com.auditflow.worker.application.port.out.RawFileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** Reads files written by api-service to the shared storage root. */
@Component
class LocalRawFileReader implements RawFileReader {

    @Override
    public byte[] read(String storagePath) {
        try {
            return Files.readAllBytes(Path.of(storagePath));
        } catch (IOException e) {
            throw new RawFileMissingException("Cannot read " + storagePath, e);
        }
    }
}
