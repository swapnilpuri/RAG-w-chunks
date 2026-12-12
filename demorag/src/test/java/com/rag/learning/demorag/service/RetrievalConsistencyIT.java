package com.rag.learning.demorag.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.ChunkRetrievalService.AnnIndexState;
import com.rag.learning.demorag.service.ChunkRetrievalService.RetrievalOutcome;
import com.rag.learning.demorag.service.ChunkRetrievalService.SearchPath;
import com.rag.learning.demorag.service.ChunkRetrievalService.StageObserver;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * REV-B1-03/04/05 (runtime side) against a disposable, migrated PostgreSQL 17 database read by rag_reader,
 * with concurrent writes by rag_ingest on separate connections. Generated vectors only.
 *
 * <ul>
 *   <li>Consistency: stage 1 and stage 2 read one snapshot; deletions and insertions between them do not
 *       change that result; a concurrent writer never makes a result inconsistent.</li>
 *   <li>Underfill: index entries of rows the snapshot cannot see crowd out visible candidates; this is
 *       detected and answered exactly in the same snapshot (or refused in strict mode). A genuinely small
 *       corpus, and rows without a usable embedding, are not underfill.</li>
 *   <li>Index drift: an index replaced after startup with another definition, or a rival vector index,
 *       is not trusted by its name and validity flags.</li>
 *   <li>Database failures inside the snapshot propagate; settings and isolation never leak to the pool.</li>
 * </ul>
 * The pool has a single connection, so the leak checks observe the connection retrieval used.
 */
@HermeticSpringBootTest
class RetrievalConsistencyIT {

    private static final long SEED = 31_415_926L;
    private static final int DOCS = 20;
    private static final int CHUNKS = 10;
    private static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    private static final String ANN = "public." + SchemaContract.ANN_INDEX;
    private static String database;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("consistency");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, "cons", DOCS, CHUNKS, DIM, SEED);
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "1");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private ChunkRetrievalService retrieval;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void resetObserver() {
        retrieval.setStageObserver(null);
    }

    private static String chunkId(int n) {
        return "cons-doc-" + (n / CHUNKS) + "-chunk-" + (n % CHUNKS);
    }

    private static List<String> ids(List<ChunkResult> chunks) {
        return chunks.stream().map(ChunkResult::getId).collect(Collectors.toList());
    }

    private static float[] near(float[] q, SplittableRandom random, double noise) {
        float[] v = q.clone();
        for (int i = 0; i < v.length; i++) {
            v[i] += (float) ((random.nextDouble() - 0.5) * noise);
        }
        return v;
    }

    /** Inserts one document with the given chunk vectors as rag_ingest, committed. */
    private static void insertDocument(Connection c, String docId, List<float[]> vectors) throws Exception {
        c.setAutoCommit(false);
        try (PreparedStatement doc = c.prepareStatement(
                "INSERT INTO document_master (id, filename, file_type, total_chunks) VALUES (?, ?, 'md', ?)");
             PreparedStatement chunk = c.prepareStatement(
                     "INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, embedding_profile_key) VALUES (?, ?, ?, ?, ?, "
                     + "(SELECT content_key FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'))")) {
            doc.setString(1, docId);
            doc.setString(2, docId + ".md");
            doc.setInt(3, vectors.size());
            doc.executeUpdate();
            for (int i = 0; i < vectors.size(); i++) {
                chunk.setString(1, docId + "-chunk-" + i);
                chunk.setString(2, docId);
                chunk.setInt(3, i);
                chunk.setString(4, "concurrent chunk " + i + " of " + docId);
                chunk.setObject(5, SyntheticCorpus.pg("vector", vectors.get(i)));
                chunk.addBatch();
            }
            chunk.executeBatch();
            c.commit();
        } finally {
            c.setAutoCommit(true);
        }
    }

    private static void deleteDocument(Connection c, String docId) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM document_master WHERE id = ?")) {
            ps.setString(1, docId);
            ps.executeUpdate();
        }
    }

    private static void admin(String... statements) throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            for (String sql : statements) {
                s.execute(sql);
            }
        }
    }

    private ChunkRetrievalService strictService() {
        RetrievalProperties strict = new RetrievalProperties();
        strict.setFallbackToExact(false);
        return new ChunkRetrievalService(jdbc, strict, transactionManager);
    }

    private static void assertInternallyConsistent(RetrievalOutcome outcome) {
        List<ChunkResult> ranked = outcome.rankedCandidates();
        for (int i = 1; i < ranked.size(); i++) {
            ChunkResult a = ranked.get(i - 1);
            ChunkResult b = ranked.get(i);
            assertThat(a.getDistance() < b.getDistance()
                    || (a.getDistance() == b.getDistance() && a.getId().compareTo(b.getId()) < 0))
                    .as("deterministic order at %d", i).isTrue();
        }
        assertThat(ranked).allSatisfy(c -> assertThat(c.getDistance()).isNotNaN());
        if (outcome.path() == SearchPath.ANN_EXACT_RERANK) {
            assertThat(ranked).hasSize(outcome.stageOneCandidates());
        } else {
            assertThat(outcome.fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_CANDIDATE_UNDERFILL);
        }
    }

    // ------------------------------------------------------------------ REV-B1-04 consistency

    @Test
    void writesBetweenCandidateSelectionAndRerankDoNotChangeThatResult() throws Exception {
        int n = 42; // document 4
        float[] q = SyntheticCorpus.vector(SEED, n, DIM);
        try (Connection ingest = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            retrieval.setStageObserver(new StageObserver() {
                @Override
                public void afterCandidates(List<String> candidateIds) {
                    try {
                        assertThat(candidateIds).contains(chunkId(n));
                        deleteDocument(ingest, "cons-doc-4");                // removes the best candidate
                        insertDocument(ingest, "late", List.of(q.clone()));  // a perfect match arrives
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
            });
            RetrievalOutcome during = retrieval.retrieve(q);
            retrieval.setStageObserver(null);
            assertThat(during.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
            assertThat(during.rankedCandidates()).hasSize(during.stageOneCandidates()); // nothing vanished
            assertThat(during.rankedCandidates().get(0).getId()).isEqualTo(chunkId(n));
            assertThat(during.rankedCandidates().get(0).getDistance()).isCloseTo(0.0, within(1e-6));
            assertThat(ids(during.rankedCandidates())).doesNotContain("late-chunk-0");

            RetrievalOutcome after = retrieval.retrieve(q);
            assertThat(after.rankedCandidates().get(0).getId()).isEqualTo("late-chunk-0");
            assertThat(ids(after.rankedCandidates())).doesNotContain(chunkId(n));
            deleteDocument(ingest, "late");
        }
    }

    @Test
    void concurrentIngestionAndDeletionNeverProduceAnInconsistentResult() throws Exception {
        AtomicBoolean stop = new AtomicBoolean();
        AtomicReference<Throwable> writerFailure = new AtomicReference<>();
        AtomicInteger writes = new AtomicInteger();
        Thread writer = new Thread(() -> {
            SplittableRandom random = new SplittableRandom(SEED + 7);
            try (Connection ingest = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
                for (int i = 0; !stop.get(); i++) {
                    float[] base = SyntheticCorpus.vector(SEED, 100 + random.nextInt(100), DIM);
                    List<float[]> vectors = new ArrayList<>();
                    for (int k = 0; k < 8; k++) {
                        vectors.add(near(base, random, 0.002));
                    }
                    insertDocument(ingest, "churn-" + i, vectors);
                    if (i > 0) {
                        deleteDocument(ingest, "churn-" + (i - 1));
                    }
                    writes.incrementAndGet();
                }
                ingest.createStatement().execute("DELETE FROM document_master WHERE id LIKE 'churn-%'");
            } catch (Throwable t) {
                writerFailure.set(t);
            }
        });
        writer.start();
        Map<SearchPath, Integer> paths = new java.util.EnumMap<>(SearchPath.class);
        try {
            SplittableRandom random = new SplittableRandom(SEED + 11);
            for (int i = 0; i < 40; i++) {
                int n = 100 + random.nextInt(100);
                if (n % 7 == 6) {
                    continue;
                }
                RetrievalOutcome outcome = retrieval.retrieve(SyntheticCorpus.vector(SEED, n, DIM));
                assertInternallyConsistent(outcome);
                paths.merge(outcome.path(), 1, Integer::sum);
            }
        } finally {
            stop.set(true);
            writer.join(60_000);
        }
        assertThat(writerFailure.get()).isNull();
        System.out.printf("RETRIEVAL-CONSISTENCY concurrent writes=%d paths=%s%n", writes.get(), paths);
        assertThat(writes.get()).isPositive();
        admin("VACUUM document_chunks");
    }

    // ------------------------------------------------------------------ REV-B1-03 underfill and small corpus

    @Test
    void invisibleEntriesThatCrowdOutCandidatesAreDetectedAsUnderfillAndAnsweredExactly() throws Exception {
        int n = 77;
        float[] q = SyntheticCorpus.vector(SEED, n, DIM);
        List<String> expected = ids(retrieval.exactSearch(EmbeddingVectors.toPgVectorText(q), 40));
        SplittableRandom random = new SplittableRandom(SEED + 3);
        try (Connection ingest = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            StageObserver crowd = new StageObserver() {
                private int batch;

                @Override
                public void beforeCandidateSelection() {
                    // Inside the retrieval transaction, after its settings: use the HNSW index on this small table
                    // and stop the scan after the first ef_search batch, as an exhausted hnsw.max_scan_tuples
                    // budget does on a large corpus (pgvector 1.0.0 otherwise iterates past invisible entries).
                    jdbc.execute("SET LOCAL enable_seqscan = off");
                    jdbc.execute("SET LOCAL hnsw.iterative_scan = off");
                    List<float[]> vectors = new ArrayList<>();
                    for (int i = 0; i < 150; i++) {
                        vectors.add(near(q, random, 0.0005));
                    }
                    try {
                        insertDocument(ingest, "crowd-" + batch++, vectors); // committed, invisible to the snapshot
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
            };
            retrieval.setStageObserver(crowd);
            RetrievalOutcome outcome = retrieval.retrieve(q);
            retrieval.setStageObserver(null);
            assertThat(outcome.path()).isEqualTo(SearchPath.EXACT);
            assertThat(outcome.fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_CANDIDATE_UNDERFILL);
            assertThat(outcome.stageOneCandidates()).isBetween(0, 39);
            assertThat(ids(outcome.rankedCandidates())).isEqualTo(expected); // the snapshot's exact answer

            // The first crowd is committed and would now be visible (genuine neighbours, no underfill):
            // delete it. Its dead entries and the next crowd are both invisible to the strict call's snapshot.
            ingest.createStatement().execute("DELETE FROM document_master WHERE id LIKE 'crowd-%'");
            ChunkRetrievalService strict = strictService();
            strict.setStageObserver(crowd);
            assertThatThrownBy(() -> strict.retrieve(q))
                    .isInstanceOf(ChunkRetrievalService.RetrievalUnavailableException.class)
                    .hasMessageContaining(ChunkRetrievalService.FALLBACK_ANN_CANDIDATE_UNDERFILL);
            ingest.createStatement().execute("DELETE FROM document_master WHERE id LIKE 'crowd-%'");
        }
        admin("VACUUM document_chunks");
        assertThat(retrieval.retrieve(q).path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
    }

    @Test
    void aSmallCorpusAndRowsWithoutUsableEmbeddingsAreNotUnderfill() throws Exception {
        String small = DisposablePostgres.freshMigratedDatabase("small_corpus");
        String empty = DisposablePostgres.freshMigratedDatabase("empty_corpus");
        try (Connection ingest = DisposablePostgres.connect(small, SchemaContract.ROLE_INGEST)) {
            List<float[]> vectors = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                vectors.add(SyntheticCorpus.vector(SEED + 99, i, DIM));
            }
            insertDocument(ingest, "small", vectors);
            try (Statement s = ingest.createStatement()) {
                s.execute("INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding) "
                        + "VALUES ('small-null', 'small', 10, 'no embedding', NULL)");
            }
            try (PreparedStatement ps = ingest.prepareStatement("INSERT INTO document_chunks (id, document_id, chunk_index, "
                    + "content, embedding, embedding_profile_key) VALUES ('small-zero', 'small', 11, 'zero vector', ?, "
                    + "(SELECT content_key FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'))")) {
                ps.setObject(1, SyntheticCorpus.pg("vector", new float[DIM]));
                ps.executeUpdate();
            }
        }
        float[] q = SyntheticCorpus.vector(SEED + 99, 2, DIM);
        for (boolean fallbackAllowed : new boolean[]{true, false}) {
            RetrievalProperties properties = new RetrievalProperties();
            properties.setFallbackToExact(fallbackAllowed);

            RetrievalOutcome outcome = serviceFor(small, properties).retrieve(q);
            assertThat(outcome.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
            assertThat(outcome.fallbackReason()).isNull();
            assertThat(outcome.corpusSmallerThanCandidates()).isTrue();
            // 5 from an index scan; up to 7 when the planner scans the tiny table (unusable rows sort last).
            assertThat(outcome.stageOneCandidates()).isBetween(5, 7);
            assertThat(ids(outcome.rankedCandidates())).hasSize(5).startsWith("small-chunk-2")
                    .doesNotContain("small-null", "small-zero");

            RetrievalOutcome none = serviceFor(empty, properties).retrieve(q);
            assertThat(none.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
            assertThat(none.fallbackReason()).isNull();
            assertThat(none.rankedCandidates()).isEmpty();
            assertThat(none.corpusSmallerThanCandidates()).isTrue();
        }
    }

    private static ChunkRetrievalService serviceFor(String db, RetrievalProperties properties) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(DisposablePostgres.url(Server.PG17, db),
                SchemaContract.ROLE_READER, DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        return new ChunkRetrievalService(new JdbcTemplate(dataSource), properties,
                new DataSourceTransactionManager(dataSource));
    }

    // ------------------------------------------------------------------ REV-B1-05 index drift after startup

    @Test
    void anIndexReplacedOrRivalledAfterStartupIsNotTrustedByItsName() throws Exception {
        float[] q = SyntheticCorpus.vector(SEED, 101, DIM);
        String halfvec = "(embedding::halfvec(" + DIM + ")) ";
        try {
            admin("DROP INDEX CONCURRENTLY " + ANN, "CREATE INDEX CONCURRENTLY " + SchemaContract.ANN_INDEX
                    + " ON public.document_chunks USING hnsw (" + halfvec + "halfvec_l2_ops) WITH (m = 16, ef_construction = 64)");
            assertThat(retrieval.annIndexState()).isEqualTo(AnnIndexState.DEFINITION_MISMATCH);
            RetrievalOutcome replaced = retrieval.retrieve(q);
            assertThat(replaced.path()).isEqualTo(SearchPath.EXACT);
            assertThat(replaced.fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_INDEX_DEFINITION_MISMATCH);
            assertThat(replaced.rankedCandidates().get(0).getId()).isEqualTo(chunkId(101));
            assertThatThrownBy(() -> strictService().retrieve(q))
                    .isInstanceOf(ChunkRetrievalService.RetrievalUnavailableException.class)
                    .hasMessageContaining(ChunkRetrievalService.FALLBACK_ANN_INDEX_DEFINITION_MISMATCH);

            admin("DROP INDEX CONCURRENTLY " + ANN, SchemaContract.ANN_INDEX_DEFINITION,
                    "CREATE INDEX document_chunks_rival_idx ON public.document_chunks USING hnsw ("
                            + halfvec + "halfvec_cosine_ops) WITH (m = 8, ef_construction = 32)");
            assertThat(retrieval.annIndexState()).isEqualTo(AnnIndexState.DEFINITION_MISMATCH);
            assertThat(retrieval.retrieve(q).fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_INDEX_DEFINITION_MISMATCH);

            admin("DROP INDEX public.document_chunks_rival_idx",
                    "UPDATE pg_index SET indisvalid = false WHERE indexrelid = '" + ANN + "'::regclass");
            assertThat(retrieval.annIndexState()).isEqualTo(AnnIndexState.MISSING_OR_INVALID);
            assertThat(retrieval.retrieve(q).fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_INDEX_UNAVAILABLE);
        } finally {
            admin("DROP INDEX IF EXISTS public.document_chunks_rival_idx", "DROP INDEX IF EXISTS " + ANN,
                    SchemaContract.ANN_INDEX_DEFINITION);
        }
        assertThat(retrieval.annIndexState()).isEqualTo(AnnIndexState.USABLE);
        assertThat(retrieval.retrieve(q).path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
    }

    // ------------------------------------------------------------------ failures and pool isolation

    @Test
    void aDatabaseFailureInsideTheSnapshotPropagatesAndThePoolRecovers() {
        float[] q = SyntheticCorpus.vector(SEED, 120, DIM);
        retrieval.setStageObserver(new StageObserver() {
            @Override
            public void beforeCandidateSelection() {
                Integer pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class); // the retrieval's connection
                try {
                    admin("SELECT pg_terminate_backend(" + pid + ")");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        assertThatThrownBy(() -> retrieval.retrieve(q)).isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(ChunkRetrievalService.RetrievalUnavailableException.class);
        retrieval.setStageObserver(null);
        RetrievalOutcome recovered = retrieval.retrieve(q);
        assertThat(recovered.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
        assertThat(recovered.rankedCandidates().get(0).getId()).isEqualTo(chunkId(120));
    }

    @Test
    void snapshotIsolationAndStageOneSettingsNeverLeakToThePooledConnection() {
        float[] q = SyntheticCorpus.vector(SEED, 130, DIM);
        Integer pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        String iterativeScanDefault = jdbc.queryForObject("SHOW hnsw.iterative_scan", String.class);
        retrieval.retrieve(q);
        RetrievalProperties exactMode = new RetrievalProperties();
        exactMode.setMode(RetrievalProperties.Mode.EXACT);
        new ChunkRetrievalService(jdbc, exactMode, transactionManager).retrieve(q);
        assertThat(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class)).as("single pooled connection").isEqualTo(pid);
        assertThat(jdbc.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("read committed");
        assertThat(jdbc.queryForObject("SHOW transaction_read_only", String.class)).isEqualTo("off");
        assertThat(jdbc.queryForObject("SHOW hnsw.ef_search", String.class)).isEqualTo("40");
        assertThat(jdbc.queryForObject("SHOW hnsw.iterative_scan", String.class)).isEqualTo(iterativeScanDefault);
        assertThat(jdbc.queryForObject("SHOW plan_cache_mode", String.class)).isEqualTo("auto");
    }
}
