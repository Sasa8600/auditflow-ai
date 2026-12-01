package com.auditflow.api.adapter.out.llm.tools;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import dev.toonformat.jtoon.JToon;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.execution.DefaultToolCallResultConverter;
import tools.jackson.databind.json.JsonMapper;

/** TOON encoding of tool results, plus the JSON vs TOON token benchmark quoted in ADR 0011. */
class ToonResultConverterTest {

    private final ToonResultConverter toon = new ToonResultConverter();

    @Test
    void listOfRecordsBecomesOneTable() {
        String out = toon.convert(
                List.of(
                        new SpendBucket(
                                "2026-10",
                                "EUR",
                                3,
                                new BigDecimal("100.00"),
                                new BigDecimal("22.00"),
                                new BigDecimal("122.00")),
                        new SpendBucket(
                                "2026-11",
                                "EUR",
                                1,
                                new BigDecimal("50.00"),
                                new BigDecimal("11.00"),
                                new BigDecimal("61.00"))),
                List.class);

        assertThat(out)
                .startsWith("[2]{key,currency,invoices,totalNet,totalVat,totalGross}:")
                .contains("2026-10,EUR,3,100,22,122") // TOON writes canonical numbers
                .contains("2026-11,EUR,1,50,11,61");
        assertThat(JToon.decodeToJson(out)).contains("\"key\":\"2026-10\"");
    }

    @Test
    void voidAndNullFallBackToJson() {
        assertThat(toon.convert(null, Void.TYPE)).isEqualTo("\"Done\"");
        assertThat(toon.convert(null, String.class)).isEqualTo("null");
    }

    @Test
    void toonNeedsFarFewerTokensThanJsonForInvoiceLists() {
        List<InvoiceSummary> invoices = IntStream.range(0, 20)
                .mapToObj(i -> new InvoiceSummary(
                        "doc-" + i,
                        "2026/%04d".formatted(i),
                        LocalDate.of(2026, 1 + i % 12, 1 + i),
                        "Rossi Forniture S.r.l.",
                        "01234567897",
                        "AuditFlow S.p.A.",
                        "EUR",
                        new BigDecimal("1000.00"),
                        new BigDecimal("220.00"),
                        new BigDecimal("1220.00"),
                        "FATTURAPA_XML",
                        1.0))
                .toList();
        Encoding tokenizer = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.O200K_BASE);

        int json = tokenizer.countTokens(JsonMapper.builder().build().writeValueAsString(invoices));
        int prettyJson = tokenizer.countTokens(new DefaultToolCallResultConverter().convert(invoices, List.class));
        int toonTokens = tokenizer.countTokens(toon.convert(invoices, List.class));

        LoggerFactory.getLogger(ToonResultConverterTest.class)
                .info(String.format(
                        "Tool result, 20 invoices: JSON %d tokens, Spring AI default JSON %d, TOON %d (%.0f%% fewer than JSON)",
                        json, prettyJson, toonTokens, 100.0 * (json - toonTokens) / json));
        assertThat(toonTokens).isLessThan((int) (json * 0.7));
    }
}
