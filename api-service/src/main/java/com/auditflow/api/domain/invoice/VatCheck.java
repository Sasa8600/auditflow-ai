package com.auditflow.api.domain.invoice;

/**
 * Result of a VAT number check.
 *
 * @param vatNumber the normalised number that was checked
 * @param country two-letter country code
 * @param valid whether the format and check digit are valid
 * @param reason short explanation
 */
public record VatCheck(String vatNumber, String country, boolean valid, String reason) {}
