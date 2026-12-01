package com.auditflow.api.domain.eval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FactMatcherTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "The total is 1028.00 EUR [1].|1028|true",
                "Il totale è 1.028,00 €.|1028|true",
                "Total: 1,028.00 EUR|1028|true",
                "L'IVA è di 178 euro.|178.00|true",
                "VAT 176,00 + 2,00|178|false",
                "Aliquota 4%|4|true",
                "Invoice 2026/0042 dated 2026-11-15|2026-11-15|true",
                "Issued by STUDIO ROSSI S.r.l.|Studio Rossi|true",
                "Issued by Rossi|Studio Rossi|false"
            })
    void matchesNumbersByValueAndTextCaseInsensitively(String answer, String fact, boolean expected) {
        assertThat(FactMatcher.contains(answer, fact)).isEqualTo(expected);
    }

    @Test
    void parsesBothNumberFormats() {
        assertThat(FactMatcher.parse("1.028,50")).isEqualByComparingTo("1028.50");
        assertThat(FactMatcher.parse("1,028.50")).isEqualByComparingTo("1028.50");
        assertThat(FactMatcher.parse("176,00")).isEqualByComparingTo("176");
        assertThat(FactMatcher.parse("1,028")).isEqualByComparingTo("1028");
        assertThat(FactMatcher.parse("1.028.000")).isEqualByComparingTo("1028000");
        assertThat(FactMatcher.parse("x")).isNull();
    }

    @Test
    void blankOrNullNeverMatches() {
        assertThat(FactMatcher.contains(null, "1")).isFalse();
        assertThat(FactMatcher.contains("1", " ")).isFalse();
    }
}
