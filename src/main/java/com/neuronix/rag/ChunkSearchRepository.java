package com.neuronix.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

@Repository
@RequiredArgsConstructor
class ChunkSearchRepository {

    /** The user id is part of the query, so no caller can reach another user's text by mistake. */
    private static final String SEARCH = """
            SELECT c.id, c.document_id, c.page_number, c.content,
                   1 - (c.embedding <=> CAST(:query AS vector)) AS score
            FROM document_chunks c
            JOIN documents d ON d.id = c.document_id
            WHERE d.user_id = :userId AND d.status = 'READY' AND d.id IN (:documentIds)
            ORDER BY %s
            LIMIT :topK
            """;
    /** Adding zero stops PostgreSQL from using the index, so every chunk in scope is compared. */
    private static final String EXACT = SEARCH.formatted("(c.embedding <=> CAST(:query AS vector)) + 0, c.id");
    private static final String INDEXED = SEARCH.formatted("c.embedding <=> CAST(:query AS vector)");

    private final NamedParameterJdbcTemplate jdbc;

    /** Exact, and fast while the scope is small. */
    List<RetrievedChunk> searchExact(Long userId, Collection<Long> documentIds, float[] query, int topK) {
        return search(EXACT, userId, documentIds, query, topK);
    }

    /**
     * Approximate, for large scopes. The index covers all users, so it keeps reading until enough chunks in scope are
     * found (needs pgvector 0.8). SET LOCAL ends with the transaction.
     */
    @Transactional
    public List<RetrievedChunk> searchIndexed(Long userId, Collection<Long> documentIds, float[] query, int topK) {
        jdbc.getJdbcTemplate().execute("SET LOCAL hnsw.iterative_scan = strict_order");
        return search(INDEXED, userId, documentIds, query, topK);
    }

    private List<RetrievedChunk> search(
            String sql, Long userId, Collection<Long> documentIds, float[] query, int topK) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("documentIds", documentIds)
                .addValue("query", Arrays.toString(query))
                .addValue("topK", topK);
        return jdbc.query(sql, parameters, (row, number) -> new RetrievedChunk(
                row.getLong("id"),
                row.getLong("document_id"),
                row.getInt("page_number"),
                row.getString("content"),
                row.getDouble("score")));
    }
}
