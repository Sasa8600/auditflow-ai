package com.auditflow.api.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Upload rules.
 *
 * @param allowedContentTypes accepted MIME types (FatturaPA XML, PDF, images)
 * @param defaultTenant tenant used until authentication lands (P5)
 */
@Validated
@ConfigurationProperties("auditflow.upload")
public record UploadProperties(
        @NotEmpty Set<String> allowedContentTypes, @NotBlank String defaultTenant) {}
