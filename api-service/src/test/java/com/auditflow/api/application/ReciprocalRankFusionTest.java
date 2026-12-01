package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.auditflow.api.domain.search.RankedChunk;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReciprocalRankFusionTest {

    static RankedChunk chunk(String id, double score) {
        return new RankedChunk(id, "doc-" + id, 0, "text " + id, Map.of("fileName", id + ".xml"), score);
    }

    @Test
    void chunkFoundByBothRetrieversWinsOverSingleFirstPlaces() {
        var vector = List.of(chunk("a", 0.9), chunk("b", 0.8));
        var keyword = List.of(chunk("c", 3.0), chunk("b", 2.0));

        List<SearchHit> hits = ReciprocalRankFusion.fuse(vector, keyword, 60);

        assertThat(hits).extracting(SearchHit::chunkId).containsExactly("b", "a", "c");
        SearchHit b = hits.get(0);
        assertThat(b.score()).isCloseTo(1.0 / 62 + 1.0 / 62, within(1e-12));
        assertThat(b.vectorRank()).isEqualTo(2);
        assertThat(b.keywordRank()).isEqualTo(2);
        assertThat(hits.get(1).keywordRank()).isNull();
        assertThat(hits.get(2).vectorRank()).isNull();
        assertThat(b.fileName()).isEqualTo("b.xml");
    }

    @Test
    void ignoresRawScoresOnlyRanksCount() {
        var vector = List.of(chunk("a", 0.01));
        var keyword = List.of(chunk("b", 1000.0));

        List<SearchHit> hits = ReciprocalRankFusion.fuse(vector, keyword, 60);

        assertThat(hits.get(0).score()).isEqualTo(hits.get(1).score());
        assertThat(hits.get(0).chunkId()).isEqualTo("a"); // tie: vector order first (stable)
    }

    @Test
    void emptyInputsGiveNoHits() {
        assertThat(ReciprocalRankFusion.fuse(List.of(), List.of(), 60)).isEmpty();
    }

    @Test
    void rejectsInvalidK() {
        assertThatThrownBy(() -> ReciprocalRankFusion.fuse(List.of(), List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
