package com.auditflow.worker.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Consumer retry policy (docs/events.md): 1 s, 4 s, 16 s, then DLQ.
 *
 * @param initialInterval first back-off
 * @param multiplier back-off multiplier
 * @param maxRetries retries after the first attempt
 */
@Validated
@ConfigurationProperties("auditflow.worker.retry")
public record RetryProperties(
        @NotNull Duration initialInterval,
        double multiplier,
        @Min(0) int maxRetries) {}
