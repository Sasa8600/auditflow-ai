package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Semantic answer cache on a real Redis Stack: tenant isolation, similarity threshold, invalidation. */
class AnswerCacheIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AnswerCache cache;

    private final GroundedAnswer answer = new GroundedAnswer(
            "The VAT of 2026/0042 is 176.00 EUR [1].",
            List.of(new Citation(1, "doc-a", 0, "a.xml", "VAT 176.00", 0.9, true)),
            "ollama",
            "qwen3:8b",
            1200);

    @Test
    void servesSameTenantUntilDocumentsChange() {
        cache.store("t-cache", "What is the VAT of invoice 2026/0042?", answer);

        assertThat(cache.lookup("t-cache", "What is the VAT of invoice 2026/0042?"))
                .contains(answer);
        assertThat(cache.lookup("t-other", "What is the VAT of invoice 2026/0042?"))
                .isEmpty();
        assertThat(cache.lookup("t-cache", "Which supplier sent the most invoices last year?"))
                .isEmpty();

        cache.invalidate("t-cache");

        assertThat(cache.lookup("t-cache", "What is the VAT of invoice 2026/0042?"))
                .isEmpty();
    }
}
