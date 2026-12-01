package com.auditflow.api.adapter.out.storage;

import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Raw file storage settings.
 *
 * @param root directory for uploaded files; must be shared with ingest-worker
 */
@Validated
@ConfigurationProperties("auditflow.storage")
public record StorageProperties(@NotNull Path root) {}
