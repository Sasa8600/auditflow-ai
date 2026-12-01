package com.auditflow.api.domain.invoice;

/**
 * A compliance finding stored by the validator.
 *
 * @param documentId document the finding belongs to
 * @param ruleId rule, e.g. {@code VAT_TOTAL_MISMATCH}
 * @param severity {@code INFO}, {@code WARN} or {@code HIGH}
 * @param field affected field, may be {@code null}
 * @param explanation human-readable explanation
 */
public record Finding(String documentId, String ruleId, String severity, String field, String explanation) {}
