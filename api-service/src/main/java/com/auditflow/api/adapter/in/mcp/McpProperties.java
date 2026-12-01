package com.auditflow.api.adapter.in.mcp;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * MCP server settings ({@code auditflow.mcp.*}).
 *
 * @param tenant tenant whose data MCP clients see. MCP calls carry no user identity yet, so the
 *     server is single-tenant by configuration until OAuth2 lands (ADR 0011)
 */
@Validated
@ConfigurationProperties("auditflow.mcp")
public record McpProperties(@NotBlank String tenant) {}
