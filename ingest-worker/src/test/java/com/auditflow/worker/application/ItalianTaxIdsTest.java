package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;

class ItalianTaxIdsTest {

    @ParameterizedTest
    @CsvSource({
        "01234567897, true",
        "09876543217, true",
        "01234567890, false",
        "0123456789, false",
        "0123456789A, false"
    })
    void partitaIva(String value, boolean valid) {
        assertThat(ItalianTaxIds.isValidPartitaIva(value)).isEqualTo(valid);
    }

    @ParameterizedTest
    @CsvSource({
        "RSSMRA80A01H501U, true",
        "rssmra80a01h501u, true",
        "RSSMRA80A01H501X, false",
        "RSSMRA80A01H50, false",
        "01234567897, true",
        "01234567890, false"
    })
    void codiceFiscale(String value, boolean valid) {
        assertThat(ItalianTaxIds.isValidCodiceFiscale(value)).isEqualTo(valid);
    }

    @ParameterizedTest
    @NullSource
    void nullIsInvalid(String value) {
        assertThat(ItalianTaxIds.isValidPartitaIva(value)).isFalse();
        assertThat(ItalianTaxIds.isValidCodiceFiscale(value)).isFalse();
    }
}
