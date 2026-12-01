package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.InvoiceReadRepository;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class InvoiceQueryServiceTest {

    private final InvoiceReadRepository repository = mock(InvoiceReadRepository.class);
    private final InvoiceQueryService service =
            new InvoiceQueryService(repository, Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

    static InvoiceSummary invoice(String id, String number) {
        return new InvoiceSummary(
                id,
                number,
                LocalDate.of(2026, 11, 3),
                "Rossi Forniture S.r.l.",
                "01234567897",
                "Bianchi S.p.A.",
                "EUR",
                new BigDecimal("800.00"),
                new BigDecimal("176.00"),
                new BigDecimal("976.00"),
                "FATTURAPA_XML",
                1.0);
    }

    @Test
    void findingsByDocumentIdOrInvoiceNumber() {
        var finding = new Finding("doc-1", "VAT_TOTAL_MISMATCH", "HIGH", "totalVat", "x");
        when(repository.findById("t-1", "doc-1")).thenReturn(Optional.of(invoice("doc-1", "2026/0042")));
        when(repository.findById("t-1", "2026/0042")).thenReturn(Optional.empty());
        when(repository.find(eq("t-1"), any())).thenReturn(List.of(invoice("doc-1", "2026/0042")));
        when(repository.findings("t-1", "doc-1")).thenReturn(List.of(finding));

        assertThat(service.findings("t-1", "doc-1")).containsExactly(finding);
        assertThat(service.findings("t-1", " 2026/0042 ")).containsExactly(finding);
        verify(repository).find("t-1", new InvoiceFilter(null, null, null, "2026/0042", 1));
    }

    @Test
    void unknownInvoiceIsNotFound() {
        when(repository.findById("t-1", "nope")).thenReturn(Optional.empty());
        when(repository.find(eq("t-1"), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.findings("t-1", "nope")).isInstanceOf(InvoiceNotFoundException.class);
        assertThatThrownBy(() -> service.findings("t-1", " ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aggregationsDefaultToLastTwelveMonthsAndValidateRange() {
        service.spendByMonth("t-1", null, null);
        verify(repository).spendByMonth("t-1", LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 1));

        service.topSuppliers("t-1", null, LocalDate.of(2026, 6, 30), 99);
        verify(repository).spendBySupplier("t-1", LocalDate.of(2025, 6, 1), LocalDate.of(2026, 6, 30), 20);

        assertThatThrownBy(() -> service.spendByMonth("t-1", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.spendByMonth("t-1", LocalDate.of(2010, 1, 1), LocalDate.of(2026, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checksItalianVatNumbers() {
        assertThat(service.checkVatNumber("IT 01234567897").valid()).isTrue();
        assertThat(service.checkVatNumber("01234567890").reason()).contains("Check digit");
        assertThat(service.checkVatNumber("123").reason()).contains("11 digits");
        assertThat(service.checkVatNumber("DE123456789").country()).isEqualTo("DE");
        assertThat(service.checkVatNumber("DE123456789").valid()).isFalse();
        assertThatThrownBy(() -> service.checkVatNumber(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void filterValidatesLimitAndRange() {
        assertThatThrownBy(() -> new InvoiceFilter(null, null, null, null, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InvoiceFilter(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1), null, null, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
