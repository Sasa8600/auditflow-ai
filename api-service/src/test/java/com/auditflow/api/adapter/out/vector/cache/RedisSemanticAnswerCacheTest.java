package com.auditflow.api.adapter.out.vector.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.params.SetParams;
import tools.jackson.databind.json.JsonMapper;

class RedisSemanticAnswerCacheTest {

    private final VectorStore store = mock(VectorStore.class);
    private final RedisClient redis = mock(RedisClient.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final RedisSemanticAnswerCache cache = new RedisSemanticAnswerCache(
            store, redis, json, new AnswerCacheProperties(true, "redis://x", 0.95, Duration.ofHours(1)));

    private final GroundedAnswer answer = new GroundedAnswer(
            "VAT is 22 [1]", List.of(new Citation(1, "doc-a", 0, "a.xml", "VAT", 0.9, true)), "ollama", "m", 50);

    @Test
    void storesQuestionVectorWithScopeAndAnswerWithTtl() {
        cache.store("t-1", "what VAT?", answer);

        var docs = ArgumentCaptor.<List<Document>>captor();
        verify(store).add(docs.capture());
        Document doc = docs.getValue().getFirst();
        assertThat(doc.getText()).isEqualTo("what VAT?");
        assertThat(doc.getMetadata()).containsEntry(RedisSemanticAnswerCache.SCOPE, cache.scope("t-1"));
        verify(redis).set(eq(RedisSemanticAnswerCache.ANSWER_PREFIX + doc.getId()), anyString(), any(SetParams.class));
        verify(redis).pexpire(RedisSemanticAnswerCache.VECTOR_PREFIX + doc.getId(), 3_600_000L);
    }

    @Test
    void lookupFiltersByScopeAndRoundTripsTheAnswer() {
        when(store.similaritySearch(any(SearchRequest.class)))
                .thenReturn(
                        List.of(Document.builder().id("id-1").text("what VAT?").build()));
        when(redis.get(RedisSemanticAnswerCache.ANSWER_PREFIX + "id-1")).thenReturn(json.writeValueAsString(answer));

        assertThat(cache.lookup("t-1", "which VAT?")).contains(answer);

        var request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(store).similaritySearch(request.capture());
        assertThat(request.getValue().getSimilarityThreshold()).isEqualTo(0.95);
        assertThat(request.getValue().getTopK()).isEqualTo(1);
        assertThat(request.getValue().getFilterExpression()).isNotNull();
    }

    @Test
    void scopeChangesWhenDataVersionIsBumped() {
        String before = cache.scope("t-1");
        when(redis.get(RedisSemanticAnswerCache.VERSION_PREFIX + "t-1")).thenReturn("1");

        assertThat(cache.scope("t-1")).isNotEqualTo(before).matches("[0-9a-f]{32}");
        assertThat(cache.scope("t-2")).isNotEqualTo(cache.scope("t-1"));
    }

    @Test
    void invalidateIncrementsTheTenantVersion() {
        cache.invalidate("t-1");

        verify(redis).incr(RedisSemanticAnswerCache.VERSION_PREFIX + "t-1");
    }

    @Test
    void redisFailuresDegradeToMisses() {
        when(store.similaritySearch(any(SearchRequest.class))).thenThrow(new IllegalStateException("down"));
        when(redis.incr(anyString())).thenThrow(new IllegalStateException("down"));
        when(redis.pexpire(anyString(), anyLong())).thenThrow(new IllegalStateException("down"));

        assertThat(cache.lookup("t-1", "q")).isEmpty();
        cache.store("t-1", "q", answer);
        cache.invalidate("t-1");
    }

    @Test
    void expiredAnswerIsAMiss() {
        when(store.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(Document.builder().id("gone").text("q").build()));

        assertThat(cache.lookup("t-1", "q")).isEmpty();
    }

    @Test
    void noopCacheAlwaysMisses() {
        var noop = new NoopAnswerCache();
        noop.store("t", "q", answer);
        noop.invalidate("t");

        assertThat(noop.lookup("t", "q")).isEmpty();
    }
}
