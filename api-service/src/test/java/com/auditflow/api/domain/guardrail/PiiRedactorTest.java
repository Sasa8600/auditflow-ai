package com.auditflow.api.domain.guardrail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PiiRedactorTest {

    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void masksEmailIbanCardCodiceFiscaleAndPhone() {
        Redaction r = redactor.redact("Mario (mario.rossi@example.it, RSSMRA85T10A562S, +39 333 123 4567) "
                + "pays from IT60 X054 2811 1010 0000 0123 456 with card 4111 1111 1111 1111.");

        assertThat(r.text())
                .isEqualTo("Mario ([EMAIL], [CODICE_FISCALE], [PHONE]) pays from [IBAN] with card [PAYMENT_CARD].");
        assertThat(r.counts())
                .containsEntry(PiiType.EMAIL, 1)
                .containsEntry(PiiType.IBAN, 1)
                .containsEntry(PiiType.PAYMENT_CARD, 1)
                .containsEntry(PiiType.CODICE_FISCALE, 1)
                .containsEntry(PiiType.PHONE, 1);
        assertThat(r.total()).isEqualTo(5);
    }

    @Test
    void keepsPartitaIvaAmountsDatesAndInvoiceNumbers() {
        String text = "Supplier P.IVA 01234567897, invoice 2026/0042 of 2026-03-15, total 1,076.00 EUR, 12345 pcs.";

        Redaction r = redactor.redact(text);

        assertThat(r.text()).isEqualTo(text);
        assertThat(r.total()).isZero();
    }

    @Test
    void keepsDigitRunsThatFailLuhn() {
        assertThat(redactor.redact("order 1234567890123").text()).isEqualTo("order 1234567890123");
    }

    @Test
    void masksMobileWithoutPrefixAndCompactIban() {
        Redaction r = redactor.redact("call 3331234567, IBAN IT60X0542811101000000123456");

        assertThat(r.text()).isEqualTo("call [PHONE], IBAN [IBAN]");
    }

    @Test
    void handlesNullAndEmpty() {
        assertThat(redactor.redact(null).text()).isEmpty();
        assertThat(redactor.redact("").total()).isZero();
    }
}
