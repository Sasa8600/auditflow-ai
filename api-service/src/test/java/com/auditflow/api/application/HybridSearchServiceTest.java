package com.auditflow.api.application;

import static com.auditflow.api.application.ReciprocalRankFusionTest.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.KeywordSearchPort;
import com.auditflow.api.application.port.out.VectorSearchPort;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import org.junit.jupiter.api.Test;

class HybridSearchServiceTest {

    private final VectorSearchPort vector = mock(VectorSearchPort.class);
    private final KeywordSearchPort keyword = mock(KeywordSearchPort.class);
    private final HybridSearchService service = new HybridSearchService(vector, keyword, 4, 60);

    @Test
    void asksBothRetrieversForCandidatesAndCutsToTopK() {
        when(vector.similar("t-1", "vat 2026/0042", 8))
                .thenReturn(List.of(chunk("a", 0.9), chunk("b", 0.8), chunk("c", 0.7)));
        when(keyword.matching("t-1", "vat 2026/0042", 8)).thenReturn(List.of(chunk("c", 1.0)));

        List<SearchHit> hits = service.search("t-1", "  vat 2026/0042 ", 2);

        assertThat(hits).extracting(SearchHit::chunkId).containsExactly("c", "a");
        verify(vector).similar("t-1", "vat 2026/0042", 8);
    }

    @Test
    void propagatesRetrieverFailure() {
        when(vector.similar(anyString(), anyString(), anyInt())).thenThrow(new IllegalStateException("db down"));
        when(keyword.matching(anyString(), anyString(), anyInt())).thenReturn(List.of());

        assertThatThrownBy(() -> service.search("t-1", "q", 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("db down");
    }

    @Test
    void validatesInput() {
        assertThatThrownBy(() -> service.search("t-1", " ", 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("t-1", "q", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("t-1", "q", 21)).isInstanceOf(IllegalArgumentException.class);
    }
}
