package com.auditflow.worker.domain.invoice;

/**
 * A rule violation found on an invoice (collection {@code compliance_findings}).
 *
 * @param ruleId stable id, e.g. {@code VAT_TOTAL_MISMATCH}
 * @param severity severity
 * @param field invoice field the finding refers to, e.g. {@code totalVat}
 * @param explanation human-readable reason with the numbers involved
 */
public record ComplianceFinding(String ruleId, Severity severity, String field, String explanation) {}
