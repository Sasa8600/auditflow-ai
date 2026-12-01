package com.auditflow.worker.adapter.out.llm;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.util.List;

/**
 * Target type for Spring AI structured output. Spring AI derives a JSON schema from this record
 * (descriptions included) and converts the model's JSON answer back into it. Kept separate from the
 * domain {@code Invoice} (anti-corruption layer): LLM output is untrusted and may be partial.
 */
record LlmInvoice(
        @JsonPropertyDescription("Invoice number exactly as printed")
        String invoiceNumber,

        @JsonPropertyDescription("Issue date in ISO format yyyy-MM-dd")
        String issueDate,

        @JsonPropertyDescription("ISO 4217 currency code, e.g. EUR")
        String currency,

        @JsonPropertyDescription("Seller / supplier (cedente prestatore)")
        LlmParty supplier,

        @JsonPropertyDescription("Buyer / customer (cessionario committente)")
        LlmParty customer,

        @JsonPropertyDescription("Invoice lines in printed order")
        List<LlmLine> lines,

        @JsonPropertyDescription("Taxable amount (imponibile) without VAT")
        BigDecimal totalNet,

        @JsonPropertyDescription("Total VAT amount (IVA)") BigDecimal totalVat,

        @JsonPropertyDescription("Total amount due including VAT")
        BigDecimal totalGross,

        @JsonPropertyDescription("Your confidence from 0.0 to 1.0 that all fields are correct")
        Double confidence) {

    record LlmParty(
            @JsonPropertyDescription("Company name or person name")
            String name,

            @JsonPropertyDescription("VAT number without country prefix (partita IVA)")
            String vatNumber,

            @JsonPropertyDescription("Italian tax code (codice fiscale) if printed")
            String taxCode,

            @JsonPropertyDescription("ISO 3166-1 alpha-2 country code of the VAT number, e.g. IT")
            String country) {}

    record LlmLine(
            @JsonPropertyDescription("Line description") String description,

            @JsonPropertyDescription("Quantity, null if not printed")
            BigDecimal quantity,

            @JsonPropertyDescription("Unit price without VAT")
            BigDecimal unitPrice,

            @JsonPropertyDescription("Line total without VAT")
            BigDecimal netAmount,

            @JsonPropertyDescription("VAT rate in percent, e.g. 22")
            BigDecimal vatRate) {}
}
