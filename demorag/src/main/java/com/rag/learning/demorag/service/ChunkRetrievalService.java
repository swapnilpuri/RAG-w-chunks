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
 * <p><b>Consistency (REV-B1-04).</b> One retrieval is one read-only REPEATABLE READ transaction: it first
 * takes {@code ACCESS SHARE} locks on both tables (so the index cannot be dropped or replaced
 * non-concurrently while it runs), then every statement (index check, candidates, usable-row count,
 * rerank, exact fallback) reads the same snapshot. A chunk deleted or inserted by a concurrent ingestion
 * after the snapshot neither disappears from nor appears in the middle of a result. The transaction-local
 * settings end with it, and the pooled connection's isolation level is restored by the transaction
 * manager.
 *
 * <p><b>Fallback contract (REV-B1-03, REV-B1-05).</b> Each case is distinguished:
 * <ul>
 *   <li>ANN index missing, not valid or not ready: {@link #FALLBACK_ANN_INDEX_UNAVAILABLE};</li>
 *   <li>an index of that name with another definition, or another vector index on the table:
 *       {@link #FALLBACK_ANN_INDEX_DEFINITION_MISMATCH} (availability is never inferred from the name and
 *       validity flags alone);</li>
 *   <li>stage 1 returned fewer candidates than there are usable rows (rows with a non-zero halfvec
 *       embedding, up to {@code candidates}), for example because index entries of rows invisible to the
 *       snapshot crowded out the visible ones: {@link #FALLBACK_ANN_CANDIDATE_UNDERFILL};</li>
 *   <li>a corpus with fewer usable rows than {@code candidates}: not a fallback; the ANN result is
 *       complete and {@link RetrievalOutcome#corpusSmallerThanCandidates()} is set;</li>
 *   <li>invalid query embeddings: a classified
 *       {@link com.rag.learning.db.contract.EmbeddingValidationException} before any SQL; stored rows
 *       without an embedding or with a zero vector are not usable and never returned;</li>
 *   <li>database failures: propagated, never an empty or fallback result.</li>
 * </ul>
 * Each fallback searches exactly in the same snapshot, or fails with
 * {@link RetrievalUnavailableException} when {@code rag.retrieval.fallback-to-exact=false}.
 *
 * <p><b>Published documents only (Batch 2B, DEF-008).</b> Results come from READY documents only; a
 * document staged by a running ingestion (PENDING) is never returned. The index cannot filter by status,
 * so stage 1 may return candidates of a PENDING document: stage 2 re-scores every candidate (keeping the
 * consistency check) and drops them; when that leaves fewer READY candidates than the snapshot has usable
 * READY rows (up to {@code candidates}), the retrieval searches exactly instead
 * ({@link #FALLBACK_ANN_CANDIDATES_NOT_READY}).
 *
 * <p><b>Evidence (Batch 2B, DEF-015/DEF-016).</b> {@link #retrieveEvidence} applies the threshold and top-K
 * and fetches the adjacent chunks of the matches with one bounded statement, in the same snapshot.
 */
@Service
@Slf4j
public class ChunkRetrievalService {

    /** Fallback reason: the ANN index is missing, not valid or not ready. */
    public static final String FALLBACK_ANN_INDEX_UNAVAILABLE = "ANN_INDEX_UNAVAILABLE";
    /** Fallback reason: the ANN index (or another vector index on the table) does not match the contract. */
    public static final String FALLBACK_ANN_INDEX_DEFINITION_MISMATCH = "ANN_INDEX_DEFINITION_MISMATCH";
    /** Fallback reason: stage 1 returned fewer candidates than the snapshot has usable rows. */
    public static final String FALLBACK_ANN_CANDIDATE_UNDERFILL = "ANN_CANDIDATE_UNDERFILL";
    /** Fallback reason: candidates of unpublished (PENDING) documents left too few READY candidates. */
    public static final String FALLBACK_ANN_CANDIDATES_NOT_READY = "ANN_CANDIDATES_NOT_READY";

    /** Upper bound of {@code rag.retrieval.adjacent-chunk-count}, so the adjacency statement stays bounded. */
    public static final int MAX_ADJACENT_WINDOW = 5;

    /** Which path produced a result. */
    public enum SearchPath {
        ANN_EXACT_RERANK,
        EXACT
    }

    /** State of the ANN index as seen by one retrieval. */
    public enum AnnIndexState {
        USABLE,
        MISSING_OR_INVALID,
        DEFINITION_MISMATCH
    }

    /**
     * Ranked candidates (best first, deterministic) with the path that produced them and, for a
     * fallback, its reason. Threshold and top-K are not yet applied. {@code stageOneCandidates} is the
     * number of ids the index returned (-1 when stage 1 did not run).
     */
    public record RetrievalOutcome(List<ChunkResult> rankedCandidates, SearchPath path, String fallbackReason,
                                   int stageOneCandidates, boolean corpusSmallerThanCandidates) {

        public RetrievalOutcome(List<ChunkResult> rankedCandidates, SearchPath path, String fallbackReason) {
            this(rankedCandidates, path, fallbackReason, -1, false);
        }
    }

    /** Test hooks inside the retrieval transaction (after its snapshot is taken). */
    interface StageObserver {
        StageObserver NONE = new StageObserver() { };

        default void beforeCandidateSelection() {
        }

        default void afterCandidates(List<String> candidateIds) {
        }
    }

    /** Stage 2 returned a different number of rows than stage 1 within one snapshot: an internal fault. */
    public static class RetrievalConsistencyException extends IllegalStateException {
        public RetrievalConsistencyException(String message) {
            super(message);
        }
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
            dm.metadata AS doc_metadata,
            dm.status AS doc_status,
            dc.kb_id,
            dc.source_start,
            dc.source_end,
            (SELECT r.id FROM rag_config_version r
              WHERE r.content_key = dc.embedding_profile_key) AS embedding_profile_id""";

    /**
     * The access-scope predicate (M3.2, ADR-0007, NFR-DAC-001) on alias {@code dc}, appended to every statement
     * that can return or count chunks. Parameters, in order: the readable knowledge-base ids ({@code varchar[]})
     * and the subject. A document with document-ACL rows is visible only when one names the subject. The ACL
     * check is a subquery, so it reads the same snapshot as the search (REV-B1-04).
     */
    static final String SCOPE_PREDICATE = " AND dc.kb_id = ANY (?::varchar[]) AND (NOT EXISTS (SELECT 1 FROM document_acl a "
            + "WHERE a.document_id = dc.document_id) OR EXISTS (SELECT 1 FROM document_acl a "
            + "WHERE a.document_id = dc.document_id AND a.subject = ?))";

    /**
     * Transaction-local stage-1 settings. Iterative index scans are pinned to {@code strict_order} (the
     * pgvector 1.0.0 default the benchmark evidence was produced with), so the scan continues past index
     * entries the snapshot cannot see instead of depending on the server's default. It still stops at
     * {@code hnsw.max_scan_tuples}; a short result is then detected as underfill.
     */
    static final String ANN_SETTINGS_SQL =
            "SELECT set_config('hnsw.ef_search', ?, true), set_config('plan_cache_mode', 'force_custom_plan', true), "
                    + "set_config('hnsw.iterative_scan', 'strict_order', true)";

    /**
     * Stage 1. The inner query is the index-ordered HNSW scan of the pre-M3.2 statement, unchanged, so its plan
     * and recall evidence stay valid; the scope predicate is applied around it in the same statement, so
     * out-of-scope candidates never leave the database. When the filter leaves fewer candidates than the scope
     * has usable rows, the underfill check (counted within the scope) falls back to the exact scoped search.
     */
    static final String ANN_CANDIDATES_SQL = "SELECT dc.id FROM (SELECT x.id, x.kb_id, x.document_id "
            + "FROM document_chunks x "
            + "ORDER BY (x.embedding::halfvec(" + SchemaContract.EMBEDDING_DIMENSIONS + ")) <=> ?::halfvec("
            + SchemaContract.EMBEDDING_DIMENSIONS + ") LIMIT ?) dc WHERE TRUE" + SCOPE_PREDICATE;

    static final String RERANK_SQL = "SELECT * FROM (SELECT " + CHUNK_COLUMNS
            + ", (dc.embedding <=> ?::vector) AS distance FROM document_chunks dc "
            + "JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.id = ANY (?) AND dc.embedding IS NOT NULL" + SCOPE_PREDICATE + ") r "
            + "WHERE r.distance <> 'NaN'::float8 ORDER BY r.distance, r.id COLLATE \"C\"";

    static final String EXACT_SQL = "SELECT * FROM (SELECT " + CHUNK_COLUMNS
            + ", (dc.embedding <=> ?::vector) AS distance FROM document_chunks dc "
            + "JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.embedding IS NOT NULL AND dm.status = '" + SchemaContract.DOCUMENT_STATUS_READY + "'"
            + SCOPE_PREDICATE + ") r "
            + "WHERE r.distance <> 'NaN'::float8 ORDER BY r.distance, r.id COLLATE \"C\" LIMIT ?";

    /** First statement of every retrieval transaction: pins the tables and their indexes (no snapshot yet). */
    static final String LOCK_SQL = "LOCK TABLE document_master, document_chunks IN ACCESS SHARE MODE";

    /**
     * The contract index's definition and flags, and the number of OTHER vector indexes (hnsw, ivfflat) on
     * document_chunks. The index must be on document_chunks with exactly the V2 definition.
     */
    static final String ANN_INDEX_STATE_SQL = "SELECT "
            + "(SELECT pg_get_indexdef(i.indexrelid) FROM pg_index i WHERE i.indexrelid = to_regclass('public."
            + SchemaContract.ANN_INDEX + "') AND i.indrelid = 'public.document_chunks'::regclass), "
            + "coalesce((SELECT i.indisvalid AND i.indisready FROM pg_index i WHERE i.indexrelid = to_regclass('public."
            + SchemaContract.ANN_INDEX + "')), false), "
            + "(SELECT count(*) FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid JOIN pg_am a ON a.oid = c.relam "
            + "WHERE i.indrelid = 'public.document_chunks'::regclass AND a.amname IN ('hnsw', 'ivfflat') "
            + "AND i.indexrelid IS DISTINCT FROM to_regclass('public." + SchemaContract.ANN_INDEX + "')), "
            + "(SELECT count(*) FROM pg_class c WHERE c.oid = to_regclass('public." + SchemaContract.ANN_INDEX + "'))";

    /**
     * Rows the cosine HNSW index can return in this snapshot (an embedding whose halfvec has a non-zero
     * norm; pgvector does not index zero vectors for cosine), counted only up to the candidate limit.
     */
    static final String USABLE_ROWS_SQL = "SELECT count(*) FROM (SELECT 1 FROM document_chunks dc "
            + "WHERE dc.embedding IS NOT NULL AND l2_norm(dc.embedding::halfvec(" + SchemaContract.EMBEDDING_DIMENSIONS
            + ")) > 0" + SCOPE_PREDICATE + " LIMIT ?) usable";

    /** USABLE_ROWS_SQL restricted to READY documents: what a complete READY result can contain. */
    static final String USABLE_READY_ROWS_SQL = "SELECT count(*) FROM (SELECT 1 FROM document_chunks dc "
            + "JOIN document_master dm ON dc.document_id = dm.id WHERE dm.status = '" + SchemaContract.DOCUMENT_STATUS_READY
            + "' AND dc.embedding IS NOT NULL AND l2_norm(dc.embedding::halfvec(" + SchemaContract.EMBEDDING_DIMENSIONS
            + ")) > 0" + SCOPE_PREDICATE + " LIMIT ?) usable";

    static final String FIND_BY_INDEX_SQL = "SELECT " + CHUNK_COLUMNS
            + " FROM document_chunks dc JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.document_id = ? AND dc.chunk_index = ? AND dm.status = '" + SchemaContract.DOCUMENT_STATUS_READY + "'"
            + SCOPE_PREDICATE;

    /** One citable chunk by id: READY documents only, within the scope (AC-M3.1-04). */
    static final String FIND_CITABLE_SQL = "SELECT " + CHUNK_COLUMNS
            + " FROM document_chunks dc JOIN document_master dm ON dc.document_id = dm.id "
            + "WHERE dc.id = ? AND dm.status = '" + SchemaContract.DOCUMENT_STATUS_READY + "'" + SCOPE_PREDICATE;

    /**
     * All adjacent chunks of a selection in ONE statement: the wanted (document id, chunk index) pairs are
     * passed as two arrays; READY documents only; deterministic order.
     */
    static final String ADJACENT_SQL = "SELECT " + CHUNK_COLUMNS
            + " FROM unnest(?::text[], ?::int[]) AS w(document_id, chunk_index) "
            + "JOIN document_chunks dc ON dc.document_id = w.document_id AND dc.chunk_index = w.chunk_index "
            + "JOIN document_master dm ON dc.document_id = dm.id WHERE dm.status = '" + SchemaContract.DOCUMENT_STATUS_READY
            + "'" + SCOPE_PREDICATE + " ORDER BY dc.document_id COLLATE \"C\", dc.chunk_index";

    /**
     * Matches (threshold and top-K applied, rank order) and their adjacent chunks, from one snapshot.
     * {@code adjacent} excludes the matches and is ordered by document id and chunk index.
     */
    public record Evidence(RetrievalOutcome outcome, List<ChunkResult> matched, List<ChunkResult> adjacent) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final RetrievalProperties properties;
    private final TransactionTemplate snapshotTransaction;
    private volatile StageObserver observer = StageObserver.NONE;

    public ChunkRetrievalService(JdbcTemplate jdbcTemplate, RetrievalProperties properties,
                                 PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
        this.snapshotTransaction = new TransactionTemplate(transactionManager);
        this.snapshotTransaction.setReadOnly(true);
        this.snapshotTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.snapshotTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    void setStageObserver(StageObserver observer) {
        this.observer = observer == null ? StageObserver.NONE : observer;
    }

    /**
     * Ranked, exactly re-scored candidates for a query embedding. The embedding is validated first
     * (dimension, finiteness, half-precision range, non-zero norm); an invalid one is rejected with a
     * classified {@link com.rag.learning.db.contract.EmbeddingValidationException}, never adjusted.
     */
    public RetrievalOutcome retrieve(float[] queryEmbedding) {
        return retrieve(queryEmbedding, RetrievalScope.legacyDefault());
    }

    /** {@link #retrieve(float[])} within an access scope (M3.2, ADR-0007). */
    public RetrievalOutcome retrieve(float[] queryEmbedding, RetrievalScope scope) {
        EmbeddingVectors.validate(queryEmbedding);
        String vectorText = EmbeddingVectors.toPgVectorText(queryEmbedding);
        if (scope.empty()) {
            return new RetrievalOutcome(List.of(), SearchPath.EXACT, null);
        }
        return snapshotTransaction.execute(status -> search(vectorText, scope));
    }

    /**
     * Retrieval for the RAG flows: ranked candidates, then the similarity threshold and top-K, then (when
     * {@code adjacentWindow > 0}) the chunks within {@code adjacentWindow} positions of each match, fetched
     * by one statement. Everything reads one snapshot.
     */
    public Evidence retrieveEvidence(float[] queryEmbedding, int topK, double similarityThreshold, int adjacentWindow) {
        return retrieveEvidence(queryEmbedding, topK, similarityThreshold, adjacentWindow, RetrievalScope.legacyDefault());
    }

    /**
     * {@link #retrieveEvidence(float[], int, double, int)} within an access scope (M3.2, ADR-0007): every
     * statement carries the scope predicate, so out-of-scope chunks are neither candidates, matches nor
     * adjacent chunks. An empty scope returns no evidence without querying.
     */
    public Evidence retrieveEvidence(float[] queryEmbedding, int topK, double similarityThreshold, int adjacentWindow,
                                     RetrievalScope scope) {
        if (topK < 1 || adjacentWindow < 0 || adjacentWindow > MAX_ADJACENT_WINDOW) {
            throw new IllegalArgumentException("topK must be >= 1 and adjacentWindow within 0.." + MAX_ADJACENT_WINDOW);
        }
        EmbeddingVectors.validate(queryEmbedding);
        String vectorText = EmbeddingVectors.toPgVectorText(queryEmbedding);
        if (scope.empty()) {
            return new Evidence(new RetrievalOutcome(List.of(), SearchPath.EXACT, null), List.of(), List.of());
        }
        return snapshotTransaction.execute(status -> {
            RetrievalOutcome outcome = search(vectorText, scope);
            List<ChunkResult> matched = outcome.rankedCandidates().stream()
                    .filter(c -> c.getSimilarity() >= similarityThreshold)
                    .limit(topK)
                    .toList();
            List<ChunkResult> adjacent = adjacentWindow == 0 || matched.isEmpty() ? List.of()
                    : adjacent(matched, adjacentWindow, scope);
            return new Evidence(outcome, matched, adjacent);
        });
    }

    /** The chunks within {@code window} positions of the matches, excluding the matches; one statement. */
    List<ChunkResult> adjacent(List<ChunkResult> matched, int window) {
        return adjacent(matched, window, RetrievalScope.legacyDefault());
    }

    List<ChunkResult> adjacent(List<ChunkResult> matched, int window, RetrievalScope scope) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (ChunkResult m : matched) {
            taken.add(m.getDocumentId() + "\u0000" + m.getChunkIndex());
        }
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<>();
        List<String> documentIds = new java.util.ArrayList<>();
        List<Integer> indexes = new java.util.ArrayList<>();
        for (ChunkResult m : matched) {
            for (int d = -window; d <= window; d++) {
                int index = m.getChunkIndex() + d;
                String key = m.getDocumentId() + "\u0000" + index;
                if (d == 0 || index < 0 || taken.contains(key) || !wanted.add(key)) {
                    continue;
                }
                documentIds.add(m.getDocumentId());
                indexes.add(index);
            }
        }
        if (documentIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.query(ADJACENT_SQL, ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("text", documentIds.toArray()));
            ps.setArray(2, ps.getConnection().createArrayOf("int4", indexes.toArray()));
            ps.setArray(3, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(4, scope.subject());
        }, this::mapChunkRow);
    }

    /** One search inside the caller's snapshot transaction. */
    private RetrievalOutcome search(String vectorText, RetrievalScope scope) {
        jdbcTemplate.execute(LOCK_SQL);
        if (properties.getMode() == RetrievalProperties.Mode.EXACT) {
            return new RetrievalOutcome(exactSearch(vectorText, properties.getCandidates(), scope), SearchPath.EXACT, null);
        }
        AnnIndexState state = annIndexState();
        if (state != AnnIndexState.USABLE) {
            return fallback(vectorText, state == AnnIndexState.DEFINITION_MISMATCH
                    ? FALLBACK_ANN_INDEX_DEFINITION_MISMATCH : FALLBACK_ANN_INDEX_UNAVAILABLE, -1, scope);
        }
        jdbcTemplate.query(ANN_SETTINGS_SQL, rs -> { }, String.valueOf(properties.getEfSearch()));
        observer.beforeCandidateSelection();
        List<String> candidateIds = jdbcTemplate.query(ANN_CANDIDATES_SQL, ps -> {
            ps.setObject(1, pgObject("halfvec", vectorText));
            ps.setInt(2, properties.getCandidates());
            ps.setArray(3, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(4, scope.subject());
        }, (rs, n) -> rs.getString(1));
        Integer usable = null;
        if (candidateIds.size() < properties.getCandidates()) {
            usable = usableRows(scope);
            if (candidateIds.size() < usable) {
                return fallback(vectorText, FALLBACK_ANN_CANDIDATE_UNDERFILL, candidateIds.size(), scope);
            }
        }
        observer.afterCandidates(candidateIds);
        List<ChunkResult> reranked = rerank(vectorText, candidateIds, scope);
        if (reranked.size() != candidateIds.size()) {
            // Legitimate only when stage 1 ran as a scan on a corpus with fewer usable rows than
            // candidates: rows without a usable embedding then sort last and stage 2 drops them.
            usable = usable == null ? usableRows(scope) : usable;
            if (reranked.size() != usable) {
                throw new RetrievalConsistencyException("stage 2 re-scored " + reranked.size() + " of "
                        + candidateIds.size() + " stage-1 candidates (" + usable + " usable rows) within one snapshot");
            }
        }
        boolean smallCorpus = usable != null && usable < properties.getCandidates();
        List<ChunkResult> ready = reranked.stream().filter(ChunkRetrievalService::isReady).toList();
        if (ready.size() < reranked.size()) {
            int usableReady = usableReadyRows(scope);
            if (ready.size() < Math.min(properties.getCandidates(), usableReady)) {
                return fallback(vectorText, FALLBACK_ANN_CANDIDATES_NOT_READY, candidateIds.size(), scope);
            }
            smallCorpus = usableReady < properties.getCandidates();
        }
        log.debug("ANN returned {} candidate ids (ef_search={}, small corpus={}), {} after exact rerank, {} READY",
                candidateIds.size(), properties.getEfSearch(), smallCorpus, reranked.size(), ready.size());
        return new RetrievalOutcome(ready, SearchPath.ANN_EXACT_RERANK, null, candidateIds.size(), smallCorpus);
    }

    private static boolean isReady(ChunkResult chunk) {
        return SchemaContract.DOCUMENT_STATUS_READY.equals(chunk.getDocumentStatus());
    }

    private int usableReadyRows(RetrievalScope scope) {
        return count(USABLE_READY_ROWS_SQL, scope);
    }

    private int usableRows(RetrievalScope scope) {
        return count(USABLE_ROWS_SQL, scope);
    }

    private int count(String sql, RetrievalScope scope) {
        List<Integer> counts = jdbcTemplate.query(sql, ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(2, scope.subject());
            ps.setInt(3, properties.getCandidates());
        }, (rs, n) -> rs.getInt(1));
        return counts.isEmpty() ? 0 : counts.get(0);
    }

    private RetrievalOutcome fallback(String vectorText, String reason, int stageOneCandidates, RetrievalScope scope) {
        if (!properties.isFallbackToExact()) {
            throw new RetrievalUnavailableException("Retrieval cannot use the ANN path (" + reason + ", index "
                    + SchemaContract.ANN_INDEX + ") and rag.retrieval.fallback-to-exact is false");
        }
        log.warn("Retrieval fallback to the exact path: reason={} (index {}, stage-1 candidates {})",
                reason, SchemaContract.ANN_INDEX, stageOneCandidates);
        return new RetrievalOutcome(exactSearch(vectorText, properties.getCandidates(), scope), SearchPath.EXACT, reason,
                stageOneCandidates, false);
    }

    /** The ANN index state right now (definition, table, flags and rival vector indexes). */
    public AnnIndexState annIndexState() {
        return jdbcTemplate.queryForObject(ANN_INDEX_STATE_SQL, (rs, n) -> {
            String definition = rs.getString(1);
            boolean validAndReady = rs.getBoolean(2);
            long rivals = rs.getLong(3);
            boolean namePresent = rs.getLong(4) > 0;
            if (rivals > 0 || (namePresent && !SchemaContract.ANN_INDEX_DEFINITION.equals(definition))) {
                return AnnIndexState.DEFINITION_MISMATCH;
            }
            return namePresent && validAndReady ? AnnIndexState.USABLE : AnnIndexState.MISSING_OR_INVALID;
        });
    }

    /** Whether the ANN index exists with the contract definition and is valid and ready right now. */
    public boolean annIndexUsable() {
        return annIndexState() == AnnIndexState.USABLE;
    }

    /** Stage 2: exact full-precision cosine distances of the candidates, deterministic order. */
    List<ChunkResult> rerank(String vectorText, List<String> candidateIds) {
        return rerank(vectorText, candidateIds, RetrievalScope.legacyDefault());
    }

    List<ChunkResult> rerank(String vectorText, List<String> candidateIds, RetrievalScope scope) {
        if (candidateIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.query(RERANK_SQL, ps -> {
            ps.setObject(1, pgObject("vector", vectorText));
            Array ids = ps.getConnection().createArrayOf("text", candidateIds.toArray());
            ps.setArray(2, ids);
            ps.setArray(3, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(4, scope.subject());
        }, this::mapChunkRow);
    }

    /** The exact reference path over the full-precision column (no index), deterministic order. */
    public List<ChunkResult> exactSearch(String vectorText, int limit) {
        return exactSearch(vectorText, limit, RetrievalScope.legacyDefault());
    }

    /** The exact path within an access scope. */
    public List<ChunkResult> exactSearch(String vectorText, int limit, RetrievalScope scope) {
        if (scope.empty()) {
            return List.of();
        }
        return jdbcTemplate.query(EXACT_SQL, ps -> {
            ps.setObject(1, pgObject("vector", vectorText));
            ps.setArray(2, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(3, scope.subject());
            ps.setInt(4, limit);
        }, this::mapChunkRow);
    }

    /**
     * Fetch a specific chunk by document id + chunk index, e.g. to pull the chunk immediately
     * before/after a retrieved chunk for extra context. Only "no such chunk" is an empty result;
     * database failures propagate.
     */
    public Optional<ChunkResult> findChunkByIndex(String documentId, int chunkIndex) {
        return findChunkByIndex(documentId, chunkIndex, RetrievalScope.legacyDefault());
    }

    /** {@link #findChunkByIndex(String, int)} within an access scope: an out-of-scope chunk is "not found". */
    public Optional<ChunkResult> findChunkByIndex(String documentId, int chunkIndex, RetrievalScope scope) {
        if (scope.empty()) {
            return Optional.empty();
        }
        List<ChunkResult> rows = jdbcTemplate.query(FIND_BY_INDEX_SQL, ps -> {
            ps.setString(1, documentId);
            ps.setInt(2, chunkIndex);
            ps.setArray(3, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(4, scope.subject());
        }, this::mapChunkRow);
        if (rows.isEmpty()) {
            log.debug("Chunk not found: doc={}, idx={}", documentId, chunkIndex);
            return Optional.empty();
        }
        return Optional.of(rows.get(0));
    }

    /**
     * The chunk a citation names, if it is a READY chunk inside the scope (AC-M3.1-04). Outside the scope, missing
     * and unpublished look the same: empty.
     */
    public java.util.Optional<ChunkResult> findCitable(String chunkId, RetrievalScope scope) {
        if (chunkId == null || chunkId.isBlank() || scope.empty()) {
            return java.util.Optional.empty();
        }
        List<ChunkResult> rows = jdbcTemplate.query(FIND_CITABLE_SQL, ps -> {
            ps.setString(1, chunkId);
            ps.setArray(2, ps.getConnection().createArrayOf("varchar", scope.kbArray()));
            ps.setString(3, scope.subject());
        }, this::mapChunkRow);
        return rows.stream().findFirst();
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
        chunk.setDocumentStatus(rs.getString("doc_status"));
        chunk.setKnowledgeBaseId(rs.getString("kb_id"));
        chunk.setSourceStart((Long) rs.getObject("source_start"));
        chunk.setSourceEnd((Long) rs.getObject("source_end"));
        chunk.setEmbeddingProfileId(rs.getString("embedding_profile_id"));
        if (hasColumn(rs, "distance")) {
            chunk.setDistance(rs.getDouble("distance"));
        }
        return chunk;
    }

    private static boolean hasColumn(ResultSet rs, String label) throws SQLException {
        java.sql.ResultSetMetaData meta = rs.getMetaData();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            if (label.equals(meta.getColumnLabel(i))) {
                return true;
            }
        }
        return false;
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
