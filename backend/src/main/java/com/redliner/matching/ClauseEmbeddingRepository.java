package com.redliner.matching;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class ClauseEmbeddingRepository {

    private final JdbcTemplate jdbc;

    public ClauseEmbeddingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Set<UUID> findExistingClauseIds(Collection<UUID> clauseIds, String modelId) {
        if (clauseIds.isEmpty()) return Set.of();
        String placeholders = String.join(",", Collections.nCopies(clauseIds.size(), "?"));
        Object[] args = new Object[clauseIds.size() + 1];
        int i = 0;
        for (UUID id : clauseIds) args[i++] = id;
        args[i] = modelId;

        List<UUID> found = jdbc.query(
                "SELECT clause_id FROM clause_embeddings WHERE clause_id IN (" + placeholders + ") AND model_id = ?",
                (rs, rowNum) -> rs.getObject("clause_id", UUID.class),
                args
        );
        return new HashSet<>(found);
    }

    public void upsert(UUID clauseId, String modelId, int dimension, float[] embedding) {
        String vectorLiteral = toPgVector(embedding);
        jdbc.update("""
                INSERT INTO clause_embeddings (clause_id, model_id, dimension, embedding)
                VALUES (?, ?, ?, ?::vector)
                ON CONFLICT (clause_id, model_id)
                DO UPDATE SET dimension = EXCLUDED.dimension, embedding = EXCLUDED.embedding
                """,
                clauseId, modelId, dimension, vectorLiteral
        );
    }

    public Map<UUID, float[]> loadEmbeddings(Collection<UUID> clauseIds, String modelId) {
        if (clauseIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", Collections.nCopies(clauseIds.size(), "?"));
        Object[] args = new Object[clauseIds.size() + 1];
        int i = 0;
        for (UUID id : clauseIds) args[i++] = id;
        args[i] = modelId;

        Map<UUID, float[]> result = new HashMap<>();
        jdbc.query(
                "SELECT clause_id, embedding::text AS vec FROM clause_embeddings WHERE clause_id IN (" + placeholders + ") AND model_id = ?",
                rs -> {
                    UUID id = rs.getObject("clause_id", UUID.class);
                    result.put(id, parsePgVector(rs.getString("vec")));
                },
                args
        );
        return result;
    }

    /**
     * Queries pgvector directly for top-k cosine similarity candidates in a target version.
     */
    public List<SimilarityCandidate> findTopSimilar(UUID sourceClauseId, UUID targetVersionId, String modelId, int limit) {
        return jdbc.query("""
                SELECT t.clause_id, 1 - (s.embedding <=> t.embedding) AS similarity
                FROM clause_embeddings s
                JOIN clauses c ON c.version_id = ?
                JOIN clause_embeddings t ON t.clause_id = c.id AND t.model_id = ?
                WHERE s.clause_id = ? AND s.model_id = ?
                ORDER BY s.embedding <=> t.embedding
                LIMIT ?
                """,
                (rs, rowNum) -> new SimilarityCandidate(
                        rs.getObject("clause_id", UUID.class),
                        rs.getDouble("similarity")
                ),
                targetVersionId, modelId, sourceClauseId, modelId, limit
        );
    }

    public record SimilarityCandidate(UUID targetClauseId, double similarity) {}

    public static String toPgVector(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 8 + 2);
        sb.append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        sb.append(']');
        return sb.toString();
    }

    public static float[] parsePgVector(String literal) {
        String trimmed = literal.trim();
        if (trimmed.startsWith("[")) trimmed = trimmed.substring(1);
        if (trimmed.endsWith("]")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.isEmpty()) return new float[0];
        String[] parts = trimmed.split(",");
        float[] vec = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vec[i] = Float.parseFloat(parts[i].trim());
        }
        return vec;
    }
}
