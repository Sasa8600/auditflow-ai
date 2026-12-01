package com.auditflow.api.application;

import com.auditflow.api.domain.chat.AgentType;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deterministic EN/IT keyword routing. Used when the LLM classifier fails or times out, so chat
 * keeps working on a slow or missing model.
 */
public final class KeywordRouter {

    private static final Pattern SPEND = Pattern.compile(
            "\\b(spend|spent|spesa|spese|speso|total[ei]?|trend|month(ly)?|mese|mensil\\w*|supplier[s]?|fornitor[ei]"
                    + "|top|budget|cost[oi]?|how much|quanto)\\b");
    private static final Pattern COMPLIANCE = Pattern.compile(
            "\\b(complian\\w*|conformit\\w*|risk[s]?|rischi\\w*|finding[s]?|anomal\\w*|psd2|gdpr|policy|audit\\w*"
                    + "|irregular\\w*|problem\\w*)\\b");
    private static final Pattern VALIDATE = Pattern.compile(
            "\\b(valid\\w*|verifica\\w*|check|controll\\w*|vat|iva|partita|codice fiscale|tax code|correct\\w*"
                    + "|corrett\\w*)\\b");

    private KeywordRouter() {}

    public static AgentType route(String message) {
        String m = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (COMPLIANCE.matcher(m).find()) {
            return AgentType.COMPLIANCE_CHECKER;
        }
        if (SPEND.matcher(m).find()) {
            return AgentType.SPEND_ANALYST;
        }
        if (VALIDATE.matcher(m).find()) {
            return AgentType.INVOICE_VALIDATOR;
        }
        return AgentType.DOCUMENT_QA;
    }
}
