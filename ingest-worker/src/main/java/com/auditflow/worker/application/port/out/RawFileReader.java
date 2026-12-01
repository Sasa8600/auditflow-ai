package com.auditflow.worker.application.port.out;

/** Reads the raw uploaded file. */
public interface RawFileReader {

    /**
     * @throws com.auditflow.worker.application.RawFileMissingException when the file is not (yet) there
     */
    byte[] read(String storagePath);
}
