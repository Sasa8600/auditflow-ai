package com.auditflow.api.domain.chat;

/** The specialised agents a chat message can be routed to. */
public enum AgentType {
    /** Questions answered from document text with citations (RAG, no tools). */
    DOCUMENT_QA,
    /** Checks one invoice: totals, VAT, tax ids, findings. */
    INVOICE_VALIDATOR,
    /** Compliance view across invoices and documents: findings, risks, policy questions. */
    COMPLIANCE_CHECKER,
    /** Spend analysis: totals per month or supplier, trends. */
    SPEND_ANALYST
}
