package com.resolveiq.embedding;

import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.rag.RetrievedChunk;
import com.resolveiq.rag.TextChunker.Chunk;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * All pgvector SQL. Plain JDBC rather than JPA because the distance operator {@code <=>} and index-aware
 * ORDER BY ... LIMIT queries are the whole point here. Similarity is 1 - cosine distance.
 *
 * <p>Column names are chosen from two constants below and never from input; all values are bound.
 */
@Repository
@RequiredArgsConstructor
public class VectorRepository {

    private static final RowMapper<TicketMatch> TICKET_MATCH = (rs, n) ->
            new TicketMatch(rs.getObject("ticket_id", UUID.class), rs.getDouble("similarity"));

    private final JdbcTemplate jdbc;

    public record TicketMatch(UUID ticketId, double similarity) {
    }

    public record TicketPair(UUID firstId, UUID secondId, double similarity) {
    }

    public record Pending(UUID id, String text) {
    }

    // ------------------------------------------------------------------ tickets

    /** Skipped quietly if the ticket has disappeared in the meantime. */
    @Transactional
    public void saveTicket(UUID ticketId, float[] lexical, Optional<float[]> semantic, String model) {
        jdbc.update("""
                INSERT INTO ticket_embeddings (ticket_id, lexical_embedding, semantic_embedding, semantic_model, updated_at)
                SELECT id, ?::vector, ?::vector, ?::varchar, now() FROM tickets WHERE id = ?
                ON CONFLICT (ticket_id) DO UPDATE SET lexical_embedding = excluded.lexical_embedding,
                    semantic_embedding = excluded.semantic_embedding, semantic_model = excluded.semantic_model,
                    updated_at = now()
                """, literal(lexical), semantic.map(VectorRepository::literal).orElse(null),
                semantic.isPresent() ? model : null, ticketId);
    }

    public Optional<float[]> findTicketVector(UUID ticketId, SearchMode mode, String model) {
        return jdbc.query("SELECT %s::text FROM ticket_embeddings e WHERE ticket_id = ? AND %s"
                        .formatted(column(mode), modelFilter(mode)),
                (rs, n) -> parse(rs.getString(1)), args(mode, model, ticketId)).stream().findFirst();
    }

    /** Nearest unfinished tickets, best first. */
    public List<TicketMatch> findSimilarOpenTickets(QueryVector query, UUID excludeId, double threshold, int limit) {
        String vector = literal(query.values());
        Object[] args = query.mode() == SearchMode.SEMANTIC
                ? new Object[] {vector, query.model(), excludeId, excludeId, vector, threshold, vector, limit}
                : new Object[] {vector, excludeId, excludeId, vector, threshold, vector, limit};
        String col = column(query.mode());
        return jdbc.query("""
                SELECT e.ticket_id, 1 - (e.%1$s <=> ?::vector) AS similarity
                FROM ticket_embeddings e JOIN tickets t ON t.id = e.ticket_id
                WHERE %2$s AND (?::uuid IS NULL OR t.id <> ?::uuid)
                  AND t.status NOT IN ('RESOLVED', 'CLOSED')
                  AND 1 - (e.%1$s <=> ?::vector) >= ?
                ORDER BY e.%1$s <=> ?::vector
                LIMIT ?
                """.formatted(col, modelFilter(query.mode())), TICKET_MATCH, args);
    }

    /**
     * Similar pairs among recent tickets. The comparison is quadratic, so it is limited to the newest
     * {@code maxTickets} rows.
     */
    public List<TicketPair> findSimilarPairs(SearchMode mode, String model, boolean openOnly, int days,
                                             double threshold, int maxTickets, int limit) {
        String col = column(mode);
        Object[] args = mode == SearchMode.SEMANTIC
                ? new Object[] {model, openOnly, days, maxTickets, threshold, limit}
                : new Object[] {openOnly, days, maxTickets, threshold, limit};
        return jdbc.query("""
                WITH recent AS MATERIALIZED (
                    SELECT t.id, t.ticket_number, e.%1$s AS v
                    FROM tickets t JOIN ticket_embeddings e ON e.ticket_id = t.id
                    WHERE %2$s AND (NOT ? OR t.status NOT IN ('RESOLVED', 'CLOSED'))
                      AND t.created_at >= now() - make_interval(days => ?)
                    ORDER BY t.created_at DESC LIMIT ?)
                SELECT a.id AS first_id, b.id AS second_id, 1 - (a.v <=> b.v) AS similarity
                FROM recent a JOIN recent b ON a.ticket_number < b.ticket_number
                WHERE 1 - (a.v <=> b.v) >= ?
                ORDER BY similarity DESC LIMIT ?
                """.formatted(col, modelFilter(mode)), (rs, n) -> new TicketPair(rs.getObject("first_id", UUID.class),
                rs.getObject("second_id", UUID.class), rs.getDouble("similarity")), args);
    }

    public List<Pending> findTicketsWithoutSemantic(String model, int limit) {
        return jdbc.query("""
                SELECT t.id, t.title || E'\\n' || t.description AS text
                FROM tickets t LEFT JOIN ticket_embeddings e ON e.ticket_id = t.id
                WHERE e.ticket_id IS NULL OR e.semantic_model IS DISTINCT FROM ?
                ORDER BY t.created_at DESC LIMIT ?
                """, PENDING, model, limit);
    }

    public List<Pending> findTicketsWithoutEmbedding(int limit) {
        return jdbc.query("""
                SELECT t.id, t.title || E'\\n' || t.description AS text FROM tickets t
                WHERE NOT EXISTS (SELECT 1 FROM ticket_embeddings e WHERE e.ticket_id = t.id) LIMIT ?
                """, PENDING, limit);
    }

    // ------------------------------------------------------------------ knowledge chunks

    /** Replaces all chunks of a document. Runs in the caller's transaction, so searches never see a gap. */
    @Transactional
    public void replaceChunks(UUID documentId, List<Chunk> chunks, List<float[]> lexical,
                              Optional<List<float[]>> semantic, String model) {
        jdbc.update("DELETE FROM knowledge_chunks WHERE document_id = ?", documentId);
        List<Object[]> rows = new java.util.ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            final int index = i;
            rows.add(new Object[] {UUID.randomUUID(), documentId, i, chunks.get(i).heading(), chunks.get(i).content(),
                    literal(lexical.get(i)), semantic.map(s -> literal(s.get(index))).orElse(null),
                    semantic.isPresent() ? model : null});
        }
        jdbc.batchUpdate("""
                INSERT INTO knowledge_chunks (id, document_id, chunk_index, heading, content, lexical_embedding,
                                              semantic_embedding, semantic_model)
                VALUES (?, ?, ?, ?, ?, ?::vector, ?::vector, ?)
                """, rows);
    }

    /** {@code audience} and {@code category} are metadata filters; null means no restriction. */
    public List<RetrievedChunk> searchChunks(QueryVector query, DocumentAudience audience, TicketCategory category,
                                             double threshold, int limit) {
        String vector = literal(query.values());
        String audienceName = audience == null ? null : audience.name();
        String categoryName = category == null ? null : category.name();
        Object[] args = query.mode() == SearchMode.SEMANTIC
                ? new Object[] {vector, query.model(), audienceName, audienceName, categoryName, categoryName, vector,
                        threshold, vector, limit}
                : new Object[] {vector, audienceName, audienceName, categoryName, categoryName, vector, threshold,
                        vector, limit};
        String col = column(query.mode());
        return jdbc.query("""
                SELECT e.document_id, d.title, e.heading, e.content, 1 - (e.%1$s <=> ?::vector) AS similarity
                FROM knowledge_chunks e JOIN knowledge_documents d ON d.id = e.document_id
                WHERE %2$s
                  AND (?::varchar IS NULL OR d.audience = ?::varchar)
                  AND (?::varchar IS NULL OR d.category = ?::varchar)
                  AND 1 - (e.%1$s <=> ?::vector) >= ?
                ORDER BY e.%1$s <=> ?::vector
                LIMIT ?
                """.formatted(col, modelFilter(query.mode())),
                (rs, n) -> new RetrievedChunk(rs.getObject("document_id", UUID.class), rs.getString("title"),
                        rs.getString("heading"), rs.getString("content"), rs.getDouble("similarity")), args);
    }

    public List<Pending> findChunksWithoutSemantic(String model, int limit) {
        return jdbc.query("""
                SELECT e.id, concat_ws(E'\\n', d.title, e.heading, e.content) AS text
                FROM knowledge_chunks e JOIN knowledge_documents d ON d.id = e.document_id
                WHERE e.semantic_model IS DISTINCT FROM ? LIMIT ?
                """, PENDING, model, limit);
    }

    public void updateChunkSemantic(UUID chunkId, float[] vector, String model) {
        jdbc.update("UPDATE knowledge_chunks SET semantic_embedding = ?::vector, semantic_model = ? WHERE id = ?",
                literal(vector), model, chunkId);
    }

    // ------------------------------------------------------------------ shared

    /**
     * Semantic search is only trustworthy once nearly every row has a vector from the current model;
     * right after switching models the index is mostly empty.
     */
    public boolean isSemanticReady(Table table, String model) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT count(*) > 0 AND count(*) FILTER (WHERE semantic_model = ?) >= 0.9 * count(*) FROM %s
                """.formatted(table.sqlName), Boolean.class, model));
    }

    public enum Table {
        TICKETS("ticket_embeddings"), CHUNKS("knowledge_chunks");

        private final String sqlName;

        Table(String sqlName) {
            this.sqlName = sqlName;
        }
    }

    private static final RowMapper<Pending> PENDING = (rs, n) ->
            new Pending(rs.getObject("id", UUID.class), rs.getString("text"));

    private static String column(SearchMode mode) {
        return mode == SearchMode.SEMANTIC ? "semantic_embedding" : "lexical_embedding";
    }

    private static String modelFilter(SearchMode mode) {
        return mode == SearchMode.SEMANTIC ? "e.semantic_model = ?" : "TRUE";
    }

    private static Object[] args(SearchMode mode, String model, UUID id) {
        return mode == SearchMode.SEMANTIC ? new Object[] {id, model} : new Object[] {id};
    }

    /** pgvector's text format: [0.1,0.2,...] */
    static String literal(float[] vector) {
        StringBuilder text = new StringBuilder(vector.length * 10).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append(vector[i]);
        }
        return text.append(']').toString();
    }

    static float[] parse(String literal) {
        String[] parts = literal.substring(1, literal.length() - 1).split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i]);
        }
        return vector;
    }
}
