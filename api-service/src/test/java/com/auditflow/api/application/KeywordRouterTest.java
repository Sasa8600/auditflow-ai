package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.domain.chat.AgentType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class KeywordRouterTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "How much did we spend per month?|SPEND_ANALYST",
                "Top fornitori del 2026|SPEND_ANALYST",
                "Quanto abbiamo speso?|SPEND_ANALYST",
                "Is the partita IVA of Rossi valid?|INVOICE_VALIDATOR",
                "Controlla la fattura 2026/0042|INVOICE_VALIDATOR",
                "Any compliance risks in October?|COMPLIANCE_CHECKER",
                "Ci sono anomalie nelle fatture?|COMPLIANCE_CHECKER",
                "What are the payment terms of Verdi?|DOCUMENT_QA"
            })
    void routesEnglishAndItalian(String message, AgentType expected) {
        assertThat(KeywordRouter.route(message)).isEqualTo(expected);
    }

    @Test
    void nullGoesToDocumentQa() {
        assertThat(KeywordRouter.route(null)).isEqualTo(AgentType.DOCUMENT_QA);
    }
}
