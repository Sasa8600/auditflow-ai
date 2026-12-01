package com.auditflow.api.adapter.out.vector;

import com.auditflow.api.application.port.out.KeywordSearchPort;
import com.auditflow.api.domain.search.RankedChunk;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Full-text search on the generated {@code content_tsv} column (GIN index), ranked with {@code
 * ts_rank_cd}. Each query term becomes its own {@code plainto_tsquery} and the terms are OR-ed: a
 * question like "VAT of invoice 2026/0042" should match chunks that contain {@code 2026/0042} even if
 * they do not contain "VAT". Terms are always bound as parameters, never concatenated into SQL.
 */
@Component
class PgFullTextSearchAdapter implements KeywordSearchPort {

    static final int MAX_TERMS = 24;

    /** Very common English and Italian words that would match almost every chunk. */
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does", "for", "from", "how", "i", "in", "is",
            "it", "me", "my", "of", "on", "or", "show", "the", "this", "to", "was", "we", "what", "when", "which",
            "who", "with", "il", "lo", "la", "gli", "le", "un", "una", "di", "da", "del", "della", "e", "è", "che",
            "per", "con", "su", "quale", "quali", "quanto", "qual", "mi", "sono", "nel", "nella");

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final JsonMapper json;

    PgFullTextSearchAdapter(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<RankedChunk> matching(String tenantId, String query, int limit) {
        List<String> terms = terms(query);
        if (terms.isEmpty()) {
            return List.of();
        }
        String tsquery = String.join(
                " || ", terms.stream().map(t -> "plainto_tsquery('simple', ?)").toList());
        String sql = """
                SELECT id::text AS id, content, metadata::text AS metadata, ts_rank_cd(content_tsv, q) AS rank
                FROM document_chunk, (SELECT %s AS q) query
                WHERE tenant_id = ? AND content_tsv @@ q
                ORDER BY rank DESC, id
                LIMIT ?
                """.formatted(tsquery);
        List<Object> params = new ArrayList<>(terms);
        params.add(tenantId);
        params.add(limit);
        return jdbc.sql(sql)
                .params(params)
                .query((rs, row) -> {
                    Map<String, Object> metadata = json.readValue(rs.getString("metadata"), MAP);
                    return new RankedChunk(
                            rs.getString("id"),
                            String.valueOf(metadata.get("documentId")),
                            ChunkMetadata.chunkIndex(metadata),
                            rs.getString("content"),
                            ChunkMetadata.publicFields(metadata),
                            rs.getDouble("rank"));
                })
                .list();
    }

    /** Whitespace-separated terms, lower-cased, trimmed of punctuation, without stop words. */
    static List<String> terms(String query) {
        Set<String> terms = new LinkedHashSet<>();
        for (String raw : query.toLowerCase(Locale.ROOT).split("\\s+")) {
            String term = raw.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
            if (term.length() > 1 && !STOP_WORDS.contains(term)) {
                terms.add(term);
            }
            if (terms.size() == MAX_TERMS) {
                break;
            }
        }
        return List.copyOf(terms);
    }
}
