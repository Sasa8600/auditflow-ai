package com.auditflow.api.adapter.out.vector;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class PgFullTextSearchAdapterTest {

    @Test
    void termsKeepIdsDropStopWordsAndPunctuation() {
        assertThat(PgFullTextSearchAdapter.terms("What is the VAT of invoice 2026/0042, from Rossi S.r.l.?"))
                .containsExactly("vat", "invoice", "2026/0042", "rossi", "s.r.l");
        assertThat(PgFullTextSearchAdapter.terms("Qual è il totale della fattura?"))
                .containsExactly("totale", "fattura");
    }

    @Test
    void termsAreDistinctAndCapped() {
        assertThat(PgFullTextSearchAdapter.terms("vat VAT vat")).containsExactly("vat");
        String many = "w1 w2 w3 w4 w5 w6 w7 w8 w9 w10 w11 w12 w13 w14 w15 w16 w17 w18 w19 w20 w21 w22 w23 w24 w25";
        assertThat(PgFullTextSearchAdapter.terms(many)).hasSize(PgFullTextSearchAdapter.MAX_TERMS);
        assertThat(PgFullTextSearchAdapter.terms("? ! a")).isEmpty();
    }

    @Test
    void chunkMetadataHidesTenantAndParsesIndex() {
        Map<String, Object> raw = Map.of("tenantId", "t-1", "distance", 0.1, "chunkIndex", "3", "fileName", "f");

        assertThat(ChunkMetadata.chunkIndex(raw)).isEqualTo(3);
        assertThat(ChunkMetadata.chunkIndex(Map.of())).isZero();
        assertThat(ChunkMetadata.publicFields(raw)).containsOnlyKeys("chunkIndex", "fileName");
    }
}
