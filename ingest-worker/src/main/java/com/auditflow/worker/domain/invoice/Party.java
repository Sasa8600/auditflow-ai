package com.auditflow.worker.domain.invoice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Supplier or customer.
 *
 * @param name company name, or first + last name for individuals
 * @param vatNumber VAT number without country prefix (Italian <i>partita IVA</i>: 11 digits)
 * @param taxCode Italian <i>codice fiscale</i> (16 chars for people, 11 digits for companies)
 * @param country ISO 3166-1 alpha-2 country of the VAT number
 */
public record Party(
        @NotBlank String name,
        String vatNumber,
        String taxCode,
        @Pattern(regexp = "[A-Z]{2}") String country) {}
