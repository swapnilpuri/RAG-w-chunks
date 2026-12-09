package com.rag.learning.demorag.service;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.demorag.config.RetrievalProperties;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.util.PGobject;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Chunk retrieval against document_chunks / document_master (M1.1-C, DEF-002 retrieval portion, HD-01,
 * DEF-004). Both {@link RagService} and {@link EnhancedRagService} use it.
 *
 * <p>Two stages, both cosine:
 * <ol>
 *   <li>ANN: the HNSW index on {@code (embedding::halfvec(3072))} with {@code halfvec_cosine_ops}
 *       returns {@code candidates} chunk ids. {@code hnsw.ef_search} and {@code plan_cache_mode} are
 *       set with {@code set_config(..., true)}, i.e. local to the read-only transaction, so no setting
 *       survives on a pooled connection.</li>
 *   <li>Exact rerank: those candidates are re-scored against the full-precision {@code vector(3072)}
 *       column ({@code <=>}, cosine distance), rows whose distance is undefined (zero vectors) are
 *       dropped, and the order is deterministic: distance, then chunk id (byte order).</li>
 * </ol>
 * The similarity threshold and top-K are applied by the callers after the rerank, on
 * {@code similarity = 1 - cosine distance}.
 *
 * <p>The exact path ({@code rag.retrieval.mode=EXACT}) searches the full-precision column without the
 * index and is the reference for recall. When the ANN index is missing or not valid, retrieval falls
 * back to the exact path with the explicit reason {@link #FALLBACK_ANN_INDEX_UNAVAILABLE}, or fails
 * when {@code rag.retrieval.fallback-to-exact=false}. Database failures are never turned into empty
 * results: they propagate.
 */
@Service
@Slf4j
public class ChunkRetrievalService {

    /** Fallback reason recorded when the ANN index cannot be used. */
    public static final String FALLBACK_ANN_INDEX_UNAVAILABLE = "ANN_INDEX_UNAVAILABLE";

    /** Which path produced a result. */
    public enum SearchPath {
        ANN_EXACT_RERANK,
        EXACT
    }

    /**
     * Ranked candidates (best first, deterministic) with the path that produced them and, for a
     * fallback, its reason. Threshold and top-K are not yet applied.
     */
    public record RetrievalOutcome(List<ChunkResult> rankedCandidates, SearchPath path, String fallbackReason) {
    }

    /** Retrieval cannot run as configured (ANN index unavailable and the exact fallback disabled). */
    public static class RetrievalUnavailableException extends RuntimeException {
        public RetrievalUnavailableException(String message) {
            super(message);
        }
    }

    private static final String CHUNK_COLUMNS = """
            dc.id,
            dc.document_id,
            dc.chunk_index,
            dc.content,
            dc.token_count,
            dc.metadata AS chunk_metadata,
            dm.filename,
            dm.file_type,
            dm.total_chunks,
            dm.metadata AS doc_metadata""";

    static final String ANN_SETTINGS_SQL =
            "SELECT set_config('hnsw.ef_search', ?, true), set_config('plan_cache_mode', 'force_custom_plan', true)";

    static final String ANN_CANDIDATES_SQL = "SELECT dc.id FROM document_chunks dc "
            + "ORDER BY (dc.embedding::halfvec(" + SchemaContract.EMBEDDING_DIMENSIONS + ")) <=> ?::halfvec("
            + SchemaContract.EMBEDDING_DIMENSIONS + ") LIMIT ?";

    static final String RERANK_SQL = "SELECT * FROM (SELECT " + CHUNK_COLUMNS
            + ", (dc.embedding <=> ?::vector) AS distance FROM document_chunks dc "
            + "JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.id = ANY (?) AND dc.embedding IS NOT NULL) r "
            + "WHERE r.distance <> 'NaN'::float8 ORDER BY r.distance, r.id COLLATE \"C\"";

    static final String EXACT_SQL = "SELECT * FROM (SELECT " + CHUNK_COLUMNS
            + ", (dc.embedding <=> ?::vector) AS distance FROM document_chunks dc "
            + "JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.embedding IS NOT NULL) r "
            + "WHERE r.distance <> 'NaN'::float8 ORDER BY r.distance, r.id COLLATE \"C\" LIMIT ?";

    private static final String ANN_INDEX_STATE_SQL = "SELECT coalesce((SELECT i.indisvalid AND i.indisready "
            + "FROM pg_index i WHERE i.indexrelid = to_regclass('public." + SchemaContract.ANN_INDEX + "')), false)";

    private static final String FIND_BY_INDEX_SQL = "SELECT " + CHUNK_COLUMNS
            + " FROM document_chunks dc JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.document_id = ? AND dc.chunk_index = ?";

    private final JdbcTemplate jdbcTemplate;
    private final RetrievalProperties properties;
    private final TransactionTemplate readOnlyTransaction;

    public ChunkRetrievalService(JdbcTemplate jdbcTemplate, RetrievalProperties properties,
                                 PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
        this.readOnlyTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Ranked, exactly re-scored candidates for a query embedding. The embedding is validated first
     * (dimension, finiteness, half-precision range, non-zero norm); an invalid one is rejected with a
     * classified {@link com.rag.learning.db.contract.EmbeddingValidationException}, never adjusted.
     */
    public RetrievalOutcome retrieve(float[] queryEmbedding) {
        EmbeddingVectors.validate(queryEmbedding);
        String vectorText = EmbeddingVectors.toPgVectorText(queryEmbedding);
        if (properties.getMode() == RetrievalProperties.Mode.EXACT) {
            return new RetrievalOutcome(exactSearch(vectorText, properties.getCandidates()), SearchPath.EXACT, null);
        }
        if (!annIndexUsable()) {
            if (!properties.isFallbackToExact()) {
                throw new RetrievalUnavailableException("The ANN index " + SchemaContract.ANN_INDEX
                        + " is missing or not valid and rag.retrieval.fallback-to-exact is false");
            }
            log.warn("Retrieval fallback to the exact path: reason={} (index {} missing or not valid)",
                    FALLBACK_ANN_INDEX_UNAVAILABLE, SchemaContract.ANN_INDEX);
            return new RetrievalOutcome(exactSearch(vectorText, properties.getCandidates()), SearchPath.EXACT,
                    FALLBACK_ANN_INDEX_UNAVAILABLE);
        }
        List<String> candidateIds = annCandidates(vectorText);
        List<ChunkResult> reranked = rerank(vectorText, candidateIds);
        log.debug("ANN returned {} candidate ids (ef_search={}), {} after exact rerank",
                candidateIds.size(), properties.getEfSearch(), reranked.size());
        return new RetrievalOutcome(reranked, SearchPath.ANN_EXACT_RERANK, null);
    }

    /** Whether the ANN index exists and is valid and ready right now. */
    public boolean annIndexUsable() {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(ANN_INDEX_STATE_SQL, Boolean.class));
    }

    /** Stage 1, inside its own read-only transaction so the settings end with it. */
    List<String> annCandidates(String vectorText) {
        return readOnlyTransaction.execute(status -> {
            jdbcTemplate.query(ANN_SETTINGS_SQL, rs -> { }, String.valueOf(properties.getEfSearch()));
            return jdbcTemplate.queryForList(ANN_CANDIDATES_SQL, String.class,
                    pgObject("halfvec", vectorText), properties.getCandidates());
        });
    }

    /** Stage 2: exact full-precision cosine distances of the candidates, deterministic order. */
    List<ChunkResult> rerank(String vectorText, List<String> candidateIds) {
        if (candidateIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.query(RERANK_SQL, ps -> {
            ps.setObject(1, pgObject("vector", vectorText));
            Array ids = ps.getConnection().createArrayOf("text", candidateIds.toArray());
            ps.setArray(2, ids);
        }, this::mapChunkRow);
    }

    /** The exact reference path over the full-precision column (no index), deterministic order. */
    public List<ChunkResult> exactSearch(String vectorText, int limit) {
        return jdbcTemplate.query(EXACT_SQL, ps -> {
            ps.setObject(1, pgObject("vector", vectorText));
            ps.setInt(2, limit);
        }, this::mapChunkRow);
    }

    /**
     * Fetch a specific chunk by document id + chunk index, e.g. to pull the chunk immediately
     * before/after a retrieved chunk for extra context. Only "no such chunk" is an empty result;
     * database failures propagate.
     */
    public Optional<ChunkResult> findChunkByIndex(String documentId, int chunkIndex) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(FIND_BY_INDEX_SQL, this::mapChunkRow,
                    documentId, chunkIndex));
        } catch (EmptyResultDataAccessException e) {
            log.debug("Chunk not found: doc={}, idx={}", documentId, chunkIndex);
            return Optional.empty();
        }
    }

    /** Count of chunks that have an embedding -- used for "why 0 results" diagnostics. */
    public int countChunksWithEmbeddings() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE embedding IS NOT NULL", Integer.class);
        return count == null ? 0 : count;
    }

    private ChunkResult mapChunkRow(ResultSet rs, int rowNum) throws SQLException {
        ChunkResult chunk = new ChunkResult();
        chunk.setId(rs.getString("id"));
        chunk.setDocumentId(rs.getString("document_id"));
        chunk.setChunkIndex(rs.getInt("chunk_index"));
        chunk.setContent(rs.getString("content"));
        chunk.setTokenCount((Integer) rs.getObject("token_count"));
        chunk.setChunkMetadata(rs.getString("chunk_metadata"));
        chunk.setFilename(rs.getString("filename"));
        chunk.setFileType(rs.getString("file_type"));
        chunk.setTotalChunks((Integer) rs.getObject("total_chunks"));
        chunk.setDocMetadata(rs.getString("doc_metadata"));
        if (rs.getMetaData().getColumnCount() > 10) {
            chunk.setDistance(rs.getDouble("distance"));
        }
        return chunk;
    }

    private static PGobject pgObject(String type, String value) {
        try {
            PGobject object = new PGobject();
            object.setType(type);
            object.setValue(value);
            return object;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to build a pgvector parameter", e);
        }
    }
}
